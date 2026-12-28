package com.platform.name.Buisness.Subscription;

import com.platform.name.Buisness.Order.PaymentBridge;
import com.platform.name.Config.Subscription.PlatformSubscriptionProperties;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Domain.Store.StorefrontStatus;
import com.platform.name.Domain.Subscription.*;
import com.platform.name.Integration.ErpNext.EzonePay.EzonePayClient;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipEntity;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;
import com.platform.name.Persistence.Entity.Subscription.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MerchantSubscriptionService {
    private static final Set<SubscriptionPaymentStatus> PENDING = Set.of(
            SubscriptionPaymentStatus.AwaitingPayment, SubscriptionPaymentStatus.AwaitingReview);
    private final MerchantSubscriptionRepository subscriptionRepository;
    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionPaymentRepository paymentRepository;
    private final SubscriptionEzonePaymentIntentRepository ezoneIntentRepository;
    private final PlatformBillingSettingsRepository billingSettingsRepository;
    private final MembershipRepository membershipRepository;
    private final MerchantRepository merchantRepository;
    private final UserRepository userRepository;
    private final StorefrontRepository storefrontRepository;
    private final PlatformSubscriptionProperties properties;
    private final EzonePayClient ezonePayClient;
    private final SubscriptionPaymentProofService proofService;
    private final PaymentBridge bridge;

    @Transactional
    public PaymentStart startOnline(Long merchant, String subject, SubscriptionPlanCode code,
                                    SubscriptionPaymentMethod method, String key) {
        if (!bridge.enabled()) return startPayment(merchant,subject,code,method);
        requireBillingManager(merchant,subject);
        UUID id = PaymentBridge.uuid(key);
        if (method != SubscriptionPaymentMethod.EzonePay || code == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var subscription = requireSubscriptionForUpdate(merchant);
        String ref = "SUB-" + merchant + "-" + id;
        var prior = paymentRepository.findByReference(ref);
        if (prior.isPresent()) {
            if (prior.get().getPlanCode() != code) throw new ResponseStatusException(HttpStatus.CONFLICT);
            return accepted(prior.get());
        }
        var plan = planRepository.findByCode(code).filter(SubscriptionPlanEntity::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        Instant now = Instant.now();
        if (plan.getPrice().signum() <= 0 || hasPaymentInProgress(merchant,now)
                || (subscription.getCurrentPeriodEndsAt() != null && subscription.getCurrentPeriodEndsAt().isAfter(now)))
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        var projection = paymentRepository.saveAndFlush(SubscriptionPaymentEntity.builder()
                .merchantId(merchant).subscriptionId(subscription.getId()).planCode(code)
                .planName(plan.getName()).durationMonths(plan.getDurationMonths())
                .amount(money(plan.getPrice())).currency(plan.getCurrency()).reference(ref)
                .paymentMethod(method).status(SubscriptionPaymentStatus.AwaitingPayment)
                .expiresAt(now.plus(properties.getPaymentLinkTtl()).truncatedTo(java.time.temporal.ChronoUnit.MICROS))
                .build());
        bridge.subscription(merchant,projection.getId(),id,projection.getAmount(),projection.getCurrency());
        return accepted(projection);
    }

    private PaymentStart accepted(SubscriptionPaymentEntity payment) {
        return new PaymentStart(new PendingCheckout(payment.getId(),payment.getPaymentMethod(),
                payment.getPlanCode(),payment.getPlanName(),payment.getAmount(),payment.getCurrency(),
                payment.getExpiresAt(),null,false),null,null);
    }

    @Transactional
    public void recordOutcome(PaymentBridge.Outcome event) {
        var op = event.operation();
        if (!"payment.outcome.v1".equals(event.type()) || !"CAPTURE".equals(op.kind())
                || !op.operationId().equals(op.captureId())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        requireSubscriptionForUpdate(op.merchantId());
        var row = paymentRepository.findByIdForUpdate(op.subjectId()).orElseThrow(this::paymentNotFound);
        if (!row.getReference().equals("SUB-" + op.merchantId() + "-" + op.operationId())
                || !row.getCurrency().equals(op.currency()) || row.getAmount().compareTo(op.amount()) != 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (!bridge.firstDelivery(event.eventId())) return;
        if (row.getStatus() != SubscriptionPaymentStatus.AwaitingPayment) return;
        switch (event.state()) {
            case "SUCCEEDED" -> activate(row,null);
            case "DECLINED" -> row.setStatus(SubscriptionPaymentStatus.Failed);
            case "REVIEW" -> { /* Keep entitlement locked until external review. */ }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    @Transactional
    public void startTrial(Long merchantId) {
        if (subscriptionRepository.findByMerchantId(merchantId).isPresent()) return;
        Instant now = Instant.now();
        subscriptionRepository.save(MerchantSubscriptionEntity.builder()
                .merchantId(merchantId).status(MerchantSubscriptionStatus.Trialing)
                .trialStartedAt(now).trialEndsAt(addCalendarMonths(now, 2)).build());
    }

    @Transactional
    public BillingSummary summary(Long merchantId, String subject) {
        requireBillingManager(merchantId, subject);
        MerchantSubscriptionEntity subscription = requireSubscription(merchantId);
        hydratePaidEntitlement(subscription);
        expireIfNeeded(subscription, Instant.now());
        return toSummary(subscription);
    }

    @Transactional
    public List<PlanResponse> plans() {
        ensureDefaultPlans();
        return planRepository.findAll().stream().filter(SubscriptionPlanEntity::isActive)
                .sorted(Comparator.comparing(SubscriptionPlanEntity::getDurationMonths)).map(this::toPlan).toList();
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> paymentHistory(Long merchantId, String subject) {
        requireBillingManager(merchantId, subject);
        return paymentRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId).stream()
                // Older versions wrote an Ezone checkout link directly as a payment.
                // Do not present an unconfirmed checkout as payment history.
                .filter(payment -> !isUnconfirmedLegacyEzoneCheckout(payment))
                .map(this::toPayment).toList();
    }

    @Transactional(readOnly = true)
    public BankDetails bankDetails(Long merchantId, String subject) {
        requireBillingManager(merchantId, subject);
        return bankDetails();
    }

    @Transactional
    public PaymentStart startPayment(Long merchantId, String subject, SubscriptionPlanCode planCode, SubscriptionPaymentMethod method) {
        UserEntity billingUser = requireBillingManager(merchantId, subject);
        ensureDefaultPlans();
        if (planCode == null || method == null) throw new IllegalArgumentException("Choose a subscription plan and payment method");
        SubscriptionPlanEntity plan = planRepository.findByCode(planCode).filter(SubscriptionPlanEntity::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected plan is not available"));
        MerchantSubscriptionEntity subscription = requireSubscriptionForUpdate(merchantId);
        hydratePaidEntitlement(subscription);
        expireIfNeeded(subscription, Instant.now());
        if (subscription.getCurrentPeriodEndsAt() != null && subscription.getCurrentPeriodEndsAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A paid subscription or renewal is already scheduled for this store");
        }
        if (method == SubscriptionPaymentMethod.BankTransfer) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Upload the bank transfer proof to create a subscription payment"
            );
        }
        Instant now = Instant.now();
        if (hasPaymentInProgress(merchantId, now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A subscription payment is already in progress. Finish, cancel, or wait for it to expire before choosing another payment method");
        }

        SubscriptionEzonePaymentIntentEntity intent = ezoneIntentRepository.save(SubscriptionEzonePaymentIntentEntity.builder()
                .merchantId(merchantId).subscriptionId(subscription.getId()).planCode(plan.getCode()).planName(plan.getName())
                .durationMonths(plan.getDurationMonths()).amount(money(plan.getPrice())).currency(plan.getCurrency())
                .reference("SUB-" + merchantId + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT))
                .expiresAt(now.plus(properties.getPaymentLinkTtl())).build());

        if (properties.getEzoneApiKey() == null || properties.getEzoneApiKey().isBlank()) {
            ezoneIntentRepository.delete(intent);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Platform Ezone Pay billing is not configured");
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("Title", "Platform subscription");
            payload.put("OrderReference", intent.getReference());
            payload.put("IsUniqueOrderReference", true);
            payload.put("InternalReference", intent.getReference());
            payload.put("Amount", intent.getAmount());
            payload.put("Currency", 1);
            payload.put("Note", "Platform subscription payment");
            payload.put("ExpiresAt", intent.getExpiresAt().toString());
            payload.put("MaxUsageCount", 1);
            Map<String, Object> customer = new LinkedHashMap<>();
            customer.put("FirstName", billingUser.getFirstName());
            customer.put("LastName", billingUser.getLastName());
            customer.put("PhoneNumber", merchantRepository.findById(merchantId)
                    .map(value -> value.getContactPhone()).orElse(""));
            payload.put("Customer", customer);
            payload.put("ExcludedPaymentMethods", List.of());
            payload.put("RedirectUrl", returnUrl(merchantId, intent.getId()));
            JsonNode root = ezonePayClient.createPaymentLink(properties.getEzoneApiKey(), payload);
            JsonNode value = unwrap(root);
            String link = text(value, "Link", "link", "Url", "url", "PaymentLink", "paymentLink");
            String id = text(value, "Id", "id", "PaymentLinkId", "paymentLinkId");
            if (link == null || id == null || !isHttpsUrl(link)) throw new IllegalStateException("Invalid payment link response");
            intent.setPaymentLinkId(id);
            intent.setPaymentLinkUrl(link);
            return new PaymentStart(toPendingCheckout(intent), null, link);
        } catch (RuntimeException exception) {
            ezoneIntentRepository.delete(intent);
            throw exception;
        }
    }

    @Transactional
    public PaymentResponse uploadProof(Long merchantId, Long paymentId, String subject, MultipartFile file) {
        requireBillingManager(merchantId, subject);
        SubscriptionPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId)
                .filter(value -> value.getMerchantId().equals(merchantId)).orElseThrow(this::paymentNotFound);
        if (payment.getPaymentMethod() != SubscriptionPaymentMethod.BankTransfer || payment.getStatus() != SubscriptionPaymentStatus.AwaitingPayment
                || payment.getExpiresAt().isBefore(Instant.now())) throw new ResponseStatusException(HttpStatus.CONFLICT, "This payment is not ready for a proof upload");
        proofService.attach(payment, file);
        payment.setStatus(SubscriptionPaymentStatus.AwaitingReview);
        return toPayment(payment);
    }

    @Transactional
    public PaymentResponse submitBankTransferProof(
            Long merchantId,
            String subject,
            SubscriptionPlanCode planCode,
            MultipartFile file
    ) {
        requireBillingManager(merchantId, subject);
        ensureDefaultPlans();

        if (planCode == null) {
            throw new IllegalArgumentException("Choose a subscription plan");
        }

        SubscriptionPlanEntity plan = planRepository.findByCode(planCode)
                .filter(SubscriptionPlanEntity::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected plan is not available"));
        MerchantSubscriptionEntity subscription = requireSubscriptionForUpdate(merchantId);
        hydratePaidEntitlement(subscription);
        expireIfNeeded(subscription, Instant.now());

        if (subscription.getCurrentPeriodEndsAt() != null && subscription.getCurrentPeriodEndsAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A paid subscription or renewal is already scheduled for this store");
        }
        if (hasPaymentInProgress(merchantId, Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A subscription payment is already in progress. Finish, cancel, or wait for it to expire before choosing another payment method");
        }

        SubscriptionPaymentEntity payment = paymentRepository.save(SubscriptionPaymentEntity.builder()
                .merchantId(merchantId).subscriptionId(subscription.getId()).planCode(plan.getCode()).planName(plan.getName())
                .durationMonths(plan.getDurationMonths()).amount(money(plan.getPrice())).currency(plan.getCurrency())
                .paymentMethod(SubscriptionPaymentMethod.BankTransfer).status(SubscriptionPaymentStatus.AwaitingPayment)
                .reference("SUB-" + merchantId + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT))
                .expiresAt(Instant.now().plus(properties.getPaymentLinkTtl())).build());

        proofService.attach(payment, file);
        payment.setStatus(SubscriptionPaymentStatus.AwaitingReview);
        return toPayment(payment);
    }

    @Transactional
    public PaymentResponse cancelPayment(Long merchantId, Long paymentId, String subject) {
        requireBillingManager(merchantId, subject);
        SubscriptionPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId)
                .filter(value -> value.getMerchantId().equals(merchantId))
                .orElseThrow(this::paymentNotFound);

        if (payment.getPaymentMethod() != SubscriptionPaymentMethod.BankTransfer || !PENDING.contains(payment.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This payment can no longer be cancelled");
        }

        proofService.delete(payment);
        payment.setStatus(SubscriptionPaymentStatus.Cancelled);
        return toPayment(payment);
    }

    @Transactional
    public BillingSummary cancelEzoneCheckout(Long merchantId, Long checkoutId, String subject) {
        requireBillingManager(merchantId, subject);
        MerchantSubscriptionEntity subscription = requireSubscriptionForUpdate(merchantId);
        SubscriptionEzonePaymentIntentEntity checkout = ezoneIntentRepository.findByIdForUpdate(checkoutId)
                .filter(value -> value.getMerchantId().equals(merchantId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ezone checkout not found"));

        // Do not open a second route to payment while the first Ezone link can
        // still collect money. The provider link must be cancelled first.
        if (checkout.getPaymentLinkId() != null && checkout.getExpiresAt().isAfter(Instant.now())) {
            if (properties.getEzoneApiKey() == null || properties.getEzoneApiKey().isBlank()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Platform Ezone Pay billing is not configured");
            }
            ezonePayClient.deletePaymentLink(properties.getEzoneApiKey(), checkout.getPaymentLinkId());
        }
        ezoneIntentRepository.delete(checkout);
        expireIfNeeded(subscription, Instant.now());
        return toSummary(subscription);
    }

    @Transactional
    public void approve(Long paymentId, String adminSubject) {
        UserEntity admin = requirePlatformAdmin(adminSubject);
        SubscriptionPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId).orElseThrow(this::paymentNotFound);
        if (payment.getStatus() != SubscriptionPaymentStatus.AwaitingReview) throw new ResponseStatusException(HttpStatus.CONFLICT, "This payment cannot be approved");
        activate(payment, admin.getId());
    }

    @Transactional
    public void reject(Long paymentId, String adminSubject) {
        UserEntity admin = requirePlatformAdmin(adminSubject);
        SubscriptionPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId).orElseThrow(this::paymentNotFound);
        if (payment.getStatus() != SubscriptionPaymentStatus.AwaitingReview) throw new ResponseStatusException(HttpStatus.CONFLICT, "This payment cannot be rejected");
        payment.setStatus(SubscriptionPaymentStatus.Rejected); payment.setReviewedAt(Instant.now()); payment.setReviewedByUserId(admin.getId());
    }

    @Transactional
    public void reconcileEzonePayments() {
        if (properties.getEzoneApiKey() == null || properties.getEzoneApiKey().isBlank()) return;
        Instant now = Instant.now();
        ezoneIntentRepository.deleteAll(ezoneIntentRepository.findByExpiresAtBefore(now));
        for (SubscriptionEzonePaymentIntentEntity candidate : ezoneIntentRepository.findByExpiresAtAfterOrderByCreatedAtAsc(now)) {
            try {
                ezoneIntentRepository.findByIdForUpdate(candidate.getId())
                        .ifPresent(this::reconcileEzonePaymentIntent);
            } catch (RuntimeException ignored) {
                // Provider downtime is retried; do not leak provider details to merchants.
            }
        }
    }

    @Transactional
    public BillingSummary reconcileEzonePayment(Long merchantId, Long paymentId, String subject) {
        requireBillingManager(merchantId, subject);
        SubscriptionEzonePaymentIntentEntity intent = ezoneIntentRepository.findByIdForUpdate(paymentId)
                .filter(value -> value.getMerchantId().equals(merchantId)).orElse(null);
        if (intent != null) {
            reconcileEzonePaymentIntent(intent);
        } else {
            // Keep redirect links created by older releases working while they expire.
            SubscriptionPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId)
                    .filter(value -> value.getMerchantId().equals(merchantId))
                    .orElseThrow(this::paymentNotFound);
            reconcileEzonePaymentRecord(payment);
        }
        MerchantSubscriptionEntity subscription = requireSubscriptionForUpdate(merchantId);
        expireIfNeeded(subscription, Instant.now());
        return toSummary(subscription);
    }

    @Transactional
    public void expireDueSubscriptions() {
        Instant now = Instant.now();
        for (MerchantSubscriptionEntity subscription : subscriptionRepository.findAll()) expireIfNeeded(subscription, now);
    }

    /**
     * Public storefront reads are intentionally read-only.  This check can
     * expire a subscription and unpublish a storefront, so it must always run
     * in its own writable transaction rather than inheriting the caller's
     * read-only transaction.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean isStorefrontAccessAllowed(Long merchantId) {
        MerchantSubscriptionEntity subscription = requireSubscriptionForUpdate(merchantId);
        expireIfNeeded(subscription, Instant.now());
        return accessAllowed(subscription, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> adminPayments(String subject) {
        requirePlatformAdmin(subject);
        return paymentRepository.findByStatusOrderByCreatedAtAsc(SubscriptionPaymentStatus.AwaitingReview).stream().map(this::toPayment).toList();
    }

    @Transactional(readOnly = true)
    public AdminPaymentPage adminPaymentHistory(String subject, int page, int size) {
        requirePlatformAdmin(subject);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<SubscriptionPaymentEntity> paymentPage = paymentRepository.findAdminPaymentHistory(
                SubscriptionPaymentMethod.EzonePay,
                SubscriptionPaymentStatus.AwaitingPayment,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"))
        );
        List<SubscriptionPaymentEntity> payments = paymentPage.getContent();
        Map<Long, String> merchantNames = merchantRepository.findAllById(payments.stream().map(SubscriptionPaymentEntity::getMerchantId).collect(java.util.stream.Collectors.toSet()))
                .stream().collect(java.util.stream.Collectors.toMap(value -> value.getId(), value -> value.getName()));
        List<AdminPaymentResponse> items = payments.stream().map(payment -> new AdminPaymentResponse(
                toPayment(payment), merchantNames.getOrDefault(payment.getMerchantId(), "Unknown store"), payment.getMerchantId()
        )).toList();
        return new AdminPaymentPage(items, paymentPage.getNumber(), paymentPage.getSize(), paymentPage.getTotalElements(), paymentPage.getTotalPages());
    }

    @Transactional(readOnly = true)
    public ProofFile loadProofForAdmin(Long paymentId, String subject) {
        requirePlatformAdmin(subject);
        SubscriptionPaymentEntity payment = paymentRepository.findById(paymentId).orElseThrow(this::paymentNotFound);
        if (payment.getProofObjectKey() == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment proof not found");
        return new ProofFile(payment.getProofFileName(), payment.getProofContentType(), proofService.load(payment));
    }

    @Transactional
    public PlanResponse updatePlan(SubscriptionPlanCode code, String subject, BigDecimal price, Boolean active) {
        requirePlatformAdmin(subject);
        SubscriptionPlanEntity plan = planRepository.findByCode(code).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plan not found"));
        if (price != null) { if (price.signum() < 0) throw new IllegalArgumentException("Price cannot be negative"); plan.setPrice(money(price)); }
        if (active != null) plan.setActive(active);
        return toPlan(plan);
    }

    @Transactional(readOnly = true)
    public BankDetails adminBankDetails(String subject) {
        requirePlatformAdmin(subject);
        return bankDetails();
    }

    @Transactional
    public BankDetails updateBankDetails(String subject, BankDetails request) {
        requirePlatformAdmin(subject);
        if (request == null) throw new IllegalArgumentException("Bank details are required");
        PlatformBillingSettingsEntity settings = billingSettingsRepository.findById(1L).orElseGet(this::newDefaultBillingSettings);
        settings.setBankName(requireText(request.bankName(), "Bank name is required", 160));
        settings.setAccountHolder(requireText(request.accountHolder(), "Account holder is required", 160));
        settings.setAccountNumber(requireText(request.accountNumber(), "Account number is required", 120));
        settings.setIban(optionalText(request.iban(), 120));
        settings.setInstructions(optionalText(request.instructions(), 1000));
        billingSettingsRepository.save(settings);
        return bankDetails();
    }

    private void activate(SubscriptionPaymentEntity payment, Long reviewerId) {
        if (payment.getStatus() == SubscriptionPaymentStatus.Paid) return;
        MerchantSubscriptionEntity subscription = requireSubscriptionForUpdate(payment.getMerchantId());
        Instant now = Instant.now();
        // A subscription purchase activates immediately. It is not an automatic
        // renewal and never waits behind the free trial.
        subscription.setCurrentPeriodEndsAt(addCalendarMonths(now, payment.getDurationMonths()));
        subscription.setStatus(MerchantSubscriptionStatus.Active);
        payment.setStatus(SubscriptionPaymentStatus.Paid); payment.setPaidAt(now); payment.setReviewedAt(now); payment.setReviewedByUserId(reviewerId);
    }

    private void expireIfNeeded(MerchantSubscriptionEntity subscription, Instant now) {
        if (accessAllowed(subscription, now)) {
            if (subscription.getStatus() == MerchantSubscriptionStatus.Trialing
                    && !subscription.getTrialEndsAt().isAfter(now)
                    && subscription.getCurrentPeriodEndsAt() != null
                    && subscription.getCurrentPeriodEndsAt().isAfter(now)) {
                subscription.setStatus(MerchantSubscriptionStatus.Active);
            }
            return;
        }
        if (subscription.getStatus() != MerchantSubscriptionStatus.Expired) subscription.setStatus(MerchantSubscriptionStatus.Expired);
        storefrontRepository.findByMerchantId(subscription.getMerchantId()).ifPresent(storefront -> {
            if (storefront.getStatus() == StorefrontStatus.Published) storefront.setStatus(StorefrontStatus.Unpublished);
        });
    }
    private void hydratePaidEntitlement(MerchantSubscriptionEntity subscription) {
        SubscriptionPaymentEntity paid = paymentRepository.findByMerchantIdOrderByCreatedAtDesc(subscription.getMerchantId()).stream()
                .filter(value -> value.getStatus() == SubscriptionPaymentStatus.Paid)
                .findFirst().orElse(null);
        if (paid == null) return;
        Instant paymentTime = paid.getPaidAt() == null ? paid.getCreatedAt() : paid.getPaidAt();
        Instant endsAt = addCalendarMonths(paymentTime, paid.getDurationMonths());
        if (!endsAt.isAfter(Instant.now())) return;
        if (subscription.getStatus() == MerchantSubscriptionStatus.Active
                && subscription.getCurrentPeriodEndsAt() != null
                && subscription.getCurrentPeriodEndsAt().equals(endsAt)) return;
        subscription.setCurrentPeriodEndsAt(endsAt);
        subscription.setStatus(MerchantSubscriptionStatus.Active);
    }

    private boolean accessAllowed(MerchantSubscriptionEntity subscription, Instant now) {
        if (subscription.getCurrentPeriodEndsAt() != null && subscription.getCurrentPeriodEndsAt().isAfter(now)) return true;
        return subscription.getStatus() == MerchantSubscriptionStatus.Trialing && subscription.getTrialEndsAt().isAfter(now);
    }
    private boolean hasPaymentInProgress(Long merchantId, Instant now) {
        return pendingCheckout(merchantId, now) != null || (bridge.enabled() &&
                paymentRepository.existsByMerchantIdAndPaymentMethodAndStatus(merchantId,
                        SubscriptionPaymentMethod.EzonePay,SubscriptionPaymentStatus.AwaitingPayment));
    }
    private PendingCheckout pendingCheckout(Long merchantId, Instant now) {
        SubscriptionPaymentEntity bankTransfer = paymentRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId).stream()
                .filter(payment -> payment.getPaymentMethod() == SubscriptionPaymentMethod.BankTransfer
                        && PENDING.contains(payment.getStatus()))
                .findFirst().orElse(null);
        if (bankTransfer != null) {
            return new PendingCheckout(bankTransfer.getId(), SubscriptionPaymentMethod.BankTransfer,
                    bankTransfer.getPlanCode(), bankTransfer.getPlanName(), bankTransfer.getAmount(), bankTransfer.getCurrency(),
                    bankTransfer.getExpiresAt(), null, true);
        }
        return ezoneIntentRepository.findFirstByMerchantIdAndExpiresAtAfterOrderByCreatedAtDesc(merchantId, now)
                .map(this::toPendingCheckout)
                .orElse(null);
    }
    private boolean isUnconfirmedLegacyEzoneCheckout(SubscriptionPaymentEntity payment) {
        return payment.getPaymentMethod() == SubscriptionPaymentMethod.EzonePay
                && payment.getStatus() == SubscriptionPaymentStatus.AwaitingPayment;
    }

    private Instant latestFuture(MerchantSubscriptionEntity subscription, Instant now) {
        Instant current = subscription.getCurrentPeriodEndsAt();
        if (current != null && current.isAfter(now)) return current;
        if (subscription.getTrialEndsAt() != null && subscription.getTrialEndsAt().isAfter(now)) return subscription.getTrialEndsAt();
        return now;
    }

    private MerchantSubscriptionEntity requireSubscription(Long merchantId) {
        return subscriptionRepository.findByMerchantId(merchantId).orElseGet(() -> createLegacyTrial(merchantId));
    }
    private MerchantSubscriptionEntity requireSubscriptionForUpdate(Long merchantId) {
        MerchantSubscriptionEntity existing = subscriptionRepository.findByMerchantIdForUpdate(merchantId).orElse(null);
        if (existing != null) return existing;
        createLegacyTrial(merchantId);
        return subscriptionRepository.findByMerchantIdForUpdate(merchantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Subscription could not be initialized"));
    }
    private MerchantSubscriptionEntity createLegacyTrial(Long merchantId) {
        Instant now = Instant.now();
        try {
            return subscriptionRepository.saveAndFlush(MerchantSubscriptionEntity.builder()
                    .merchantId(merchantId).status(MerchantSubscriptionStatus.Trialing)
                    .trialStartedAt(now).trialEndsAt(addCalendarMonths(now, 2)).build());
        } catch (DataIntegrityViolationException race) {
            return subscriptionRepository.findByMerchantId(merchantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Subscription could not be initialized"));
        }
    }
    private UserEntity requireBillingManager(Long merchantId, String subject) {
        UserEntity user = userRepository.findByAuthProviderId(subject).orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Merchant access is required"));
        MembershipEntity membership = membershipRepository.findByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Merchant not found"));
        if (membership.getRole() != MerchantRole.Owner && membership.getRole() != MerchantRole.Admin) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Merchant billing access is required");
        return user;
    }
    private UserEntity requirePlatformAdmin(String subject) {
        UserEntity user = userRepository.findByAuthProviderId(subject).orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Platform administrator access is required"));
        if (user.getRole() != com.platform.name.Domain.UserRole.PlatformAdmin) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Platform administrator access is required");
        return user;
    }
    private BillingSummary toSummary(MerchantSubscriptionEntity value) {
        Instant now = Instant.now();
        return new BillingSummary(value.getStatus(), value.getTrialStartedAt(), value.getTrialEndsAt(),
                value.getCurrentPeriodEndsAt(), accessAllowed(value, now), pendingCheckout(value.getMerchantId(), now));
    }
    private PlanResponse toPlan(SubscriptionPlanEntity value) { return new PlanResponse(value.getCode(), value.getName(), value.getDurationMonths(), money(value.getPrice()), value.getCurrency(), value.isActive()); }
    private PaymentResponse toPayment(SubscriptionPaymentEntity value) { return new PaymentResponse(value.getId(), value.getPlanCode(), value.getPlanName(), value.getDurationMonths(), value.getAmount(), value.getCurrency(), value.getPaymentMethod(), value.getStatus(), value.getReference(), value.getPaymentLinkUrl(), value.getProofObjectKey() != null, value.getExpiresAt(), value.getPaidAt(), value.getCreatedAt()); }
    private PendingCheckout toPendingCheckout(SubscriptionEzonePaymentIntentEntity value) {
        return new PendingCheckout(value.getId(), SubscriptionPaymentMethod.EzonePay, value.getPlanCode(), value.getPlanName(),
                value.getAmount(), value.getCurrency(), value.getExpiresAt(), value.getPaymentLinkUrl(), true);
    }
    private BankDetails bankDetails() { PlatformBillingSettingsEntity settings = billingSettingsRepository.findById(1L).orElseGet(this::newDefaultBillingSettings); return new BankDetails(settings.getBankName(), settings.getAccountHolder(), settings.getAccountNumber(), settings.getIban(), settings.getInstructions()); }
    private PlatformBillingSettingsEntity newDefaultBillingSettings() { return PlatformBillingSettingsEntity.builder().id(1L).bankName(properties.getBankName()).accountHolder(properties.getBankAccountHolder()).accountNumber(properties.getBankAccountNumber()).iban(properties.getBankIban()).instructions(properties.getBankInstructions()).build(); }
    private void ensureDefaultPlans() {
        if (planRepository.count() != 0) return;
        // Flush before reading so a newly initialized development database never
        // answers the first plans request with an empty array.
        planRepository.saveAllAndFlush(List.of(
                SubscriptionPlanEntity.builder().code(SubscriptionPlanCode.ThreeMonths).name("3 months").durationMonths(3).price(new BigDecimal("150.00")).currency("LYD").active(true).build(),
                SubscriptionPlanEntity.builder().code(SubscriptionPlanCode.Yearly).name("Yearly").durationMonths(12).price(new BigDecimal("500.00")).currency("LYD").active(true).build()
        ));
    }
    private String requireText(String value, String message, int max) { String normalized = value == null ? "" : value.trim(); if (normalized.isBlank() || normalized.length() > max) throw new IllegalArgumentException(message); return normalized; }
    private String optionalText(String value, int max) { String normalized = value == null ? "" : value.trim(); if (normalized.length() > max) throw new IllegalArgumentException("Bank detail is too long"); return normalized; }
    private ResponseStatusException paymentNotFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Subscription payment not found"); }
    private BigDecimal money(BigDecimal value) { return value.setScale(2, RoundingMode.HALF_UP); }
    private String returnUrl(Long merchantId, Long paymentId) { URI base = properties.getAppBaseUrl(); if (base == null || base.getHost() == null || !("http".equalsIgnoreCase(base.getScheme()) || "https".equalsIgnoreCase(base.getScheme()))) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Platform billing return URL is not configured"); return base.toString().replaceAll("/+$", "") + "/merchant/billing?merchantId=" + merchantId + "&subscriptionPayment=" + paymentId; }
    private JsonNode unwrap(JsonNode root) { for (String field : List.of("data", "Data", "result", "Result", "value", "Value")) { JsonNode child = root == null ? null : root.get(field); if (child != null && !child.isNull()) return child; } return root; }
    private String text(JsonNode value, String... fields) { for (String field : fields) { JsonNode child = value == null ? null : value.get(field); if (child != null && !child.isNull()) { String result = child.asText(); if (result != null && !result.isBlank()) return result.trim(); } } return null; }
    private Long longValue(JsonNode value, String... fields) { try { String result = text(value, fields); return result == null ? null : Long.parseLong(result); } catch (NumberFormatException ignored) { return null; } }
    private BigDecimal decimal(JsonNode value, String... fields) { try { String result = text(value, fields); return result == null ? null : new BigDecimal(result); } catch (NumberFormatException ignored) { return null; } }
    private JsonNode firstPaid(JsonNode root) { JsonNode value = unwrap(root); JsonNode items = value != null && value.isArray() ? value : (value == null ? null : value.get("Items")); if (items == null) items = value == null ? null : value.get("items"); if (items == null || !items.isArray()) return null; for (JsonNode item : items) { String status = text(item, "StatusName", "statusName", "Status", "status"); Boolean paid = bool(item, "IsPaid", "isPaid", "Paid", "paid"); String paidAt = text(item, "PaidUtc", "paidUtc", "PaidAt", "paidAt"); if (Boolean.TRUE.equals(paid) || paidAt != null || (status != null && Set.of("paid", "completed", "successful", "success").contains(status.replaceAll("[\\s_-]+", "").toLowerCase(Locale.ROOT)))) return item; } return null; }
    private Boolean bool(JsonNode value, String... fields) { for (String field : fields) { JsonNode child = value == null ? null : value.get(field); if (child == null || child.isNull()) continue; if (child.isBoolean()) return child.asBoolean(); if (child.isTextual() && ("true".equalsIgnoreCase(child.asText()) || "false".equalsIgnoreCase(child.asText()))) return Boolean.parseBoolean(child.asText()); } return null; }
    private void reconcileEzonePaymentRecord(SubscriptionPaymentEntity payment) { if (payment.getPaymentMethod() != SubscriptionPaymentMethod.EzonePay || payment.getStatus() != SubscriptionPaymentStatus.AwaitingPayment || payment.getPaymentLinkId() == null) return; if (payment.getExpiresAt().isBefore(Instant.now())) { payment.setStatus(SubscriptionPaymentStatus.Expired); return; } JsonNode transaction = firstPaid(ezonePayClient.paymentLinkTransactions(properties.getEzoneApiKey(), payment.getPaymentLinkId(), 1, 20)); if (transaction == null) return; BigDecimal amount = decimal(transaction, "Amount", "amount", "AmountPaid", "amountPaid"); Long id = longValue(transaction, "Id", "id", "TransactionId", "transactionId"); if (id == null || amount == null || money(amount).compareTo(payment.getAmount()) != 0) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Ezone Pay payment details could not be verified"); payment.setRemoteTransactionId(id); activate(payment, null); }
    private void reconcileEzonePaymentIntent(SubscriptionEzonePaymentIntentEntity intent) {
        if (intent.getPaymentLinkId() == null) return;
        if (intent.getExpiresAt().isBefore(Instant.now())) {
            ezoneIntentRepository.delete(intent);
            return;
        }
        JsonNode transaction = firstPaid(ezonePayClient.paymentLinkTransactions(
                properties.getEzoneApiKey(), intent.getPaymentLinkId(), 1, 20));
        if (transaction == null) return;
        BigDecimal amount = decimal(transaction, "Amount", "amount", "AmountPaid", "amountPaid");
        Long transactionId = longValue(transaction, "Id", "id", "TransactionId", "transactionId");
        if (transactionId == null || amount == null || money(amount).compareTo(intent.getAmount()) != 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Ezone Pay payment details could not be verified");
        }
        SubscriptionPaymentEntity payment = paymentRepository.save(SubscriptionPaymentEntity.builder()
                .merchantId(intent.getMerchantId()).subscriptionId(intent.getSubscriptionId())
                .planCode(intent.getPlanCode()).planName(intent.getPlanName()).durationMonths(intent.getDurationMonths())
                .amount(intent.getAmount()).currency(intent.getCurrency()).paymentMethod(SubscriptionPaymentMethod.EzonePay)
                .status(SubscriptionPaymentStatus.AwaitingPayment).reference(intent.getReference())
                .paymentLinkId(intent.getPaymentLinkId()).paymentLinkUrl(intent.getPaymentLinkUrl())
                .remoteTransactionId(transactionId).expiresAt(intent.getExpiresAt()).build());
        activate(payment, null);
        ezoneIntentRepository.delete(intent);
    }
    private boolean isHttpsUrl(String url) { try { URI uri = URI.create(url); return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null; } catch (IllegalArgumentException exception) { return false; } }
    private Instant addCalendarMonths(Instant instant, int months) { return instant.atZone(ZoneOffset.UTC).plusMonths(months).toInstant(); }

    public record BillingSummary(MerchantSubscriptionStatus status, Instant trialStartedAt, Instant trialEndsAt,
                                 Instant currentPeriodEndsAt, boolean storefrontAccessAllowed, PendingCheckout pendingCheckout) {}
    public record PendingCheckout(Long id, SubscriptionPaymentMethod paymentMethod, SubscriptionPlanCode planCode,
                                  String planName, BigDecimal amount, String currency, Instant expiresAt,
                                  String redirectUrl, boolean cancellable) {}
    public record PlanResponse(SubscriptionPlanCode code, String name, int durationMonths, BigDecimal price, String currency, boolean active) {}
    public record PaymentResponse(Long id, SubscriptionPlanCode planCode, String planName, int durationMonths, BigDecimal amount, String currency, SubscriptionPaymentMethod paymentMethod, SubscriptionPaymentStatus status, String reference, String paymentLinkUrl, boolean proofUploaded, Instant expiresAt, Instant paidAt, Instant createdAt) {}
    public record PaymentStart(PendingCheckout checkout, BankDetails bankDetails, String redirectUrl) {}
    public record BankDetails(String bankName, String accountHolder, String accountNumber, String iban, String instructions) {}
    public record ProofFile(String fileName, String contentType, byte[] bytes) {}
    public record AdminPaymentResponse(PaymentResponse payment, String merchantName, Long merchantId) {}
    public record AdminPaymentPage(List<AdminPaymentResponse> items, int page, int size, long totalItems, int totalPages) {}
}
