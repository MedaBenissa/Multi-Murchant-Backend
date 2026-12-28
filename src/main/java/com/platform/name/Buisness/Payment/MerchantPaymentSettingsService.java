package com.platform.name.Buisness.Payment;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Merchant.MerchantNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Buisness.Subscription.MerchantSubscriptionService;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Payment.MerchantPaymentSettingsResponse;
import com.platform.name.Domain.Payment.PublicPaymentOptionsResponse;
import com.platform.name.Domain.Payment.UpdateMerchantPaymentSettingsRequest;
import com.platform.name.Domain.Store.StorefrontStatus;
import com.platform.name.Integration.ErpNext.EzonePay.EzonePayConnectionService;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipEntity;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantEntity;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.Payment.MerchantPaymentSettingsEntity;
import com.platform.name.Persistence.Entity.Payment.MerchantPaymentSettingsRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class MerchantPaymentSettingsService {
    @org.springframework.beans.factory.annotation.Value("${PAYMENT_BRIDGE_ENABLED:false}")
    private boolean usePaymentService;
    private final MerchantPaymentSettingsRepository settingsRepository;
    private final MerchantRepository merchantRepository;
    private final StorefrontRepository storefrontRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final EzonePayConnectionService ezonePayConnectionService;
    private final MerchantSubscriptionService merchantSubscriptionService;

    @Transactional(readOnly = true)
    public MerchantPaymentSettingsResponse getSettings(Long merchantId, String authProviderId) {
        requireAdministrator(merchantId, authProviderId);
        requireMerchant(merchantId);
        return response(settingsOrDefault(merchantId));
    }

    @Transactional
    public MerchantPaymentSettingsResponse updateSettings(
            Long merchantId,
            String authProviderId,
            UpdateMerchantPaymentSettingsRequest request
    ) {
        requireAdministrator(merchantId, authProviderId);
        requireMerchant(merchantId);
        if (request == null) {
            throw new IllegalArgumentException("Payment settings are required");
        }

        boolean cashEnabled = Boolean.TRUE.equals(request.cashEnabled());
        boolean bankTransferEnabled = Boolean.TRUE.equals(request.bankTransferEnabled());
        if (!cashEnabled && !bankTransferEnabled && !ezonePayConnectionService.checkoutReady(merchantId)) {
            throw new IllegalArgumentException("Enable cash or bank transfer unless Ezone Pay is connected and ready");
        }

        String bankName = text(request.bankName(), 120);
        String holder = text(request.accountHolderName(), 160);
        String accountNumber = compact(request.accountNumber(), 80);
        String iban = compact(request.iban(), 80);
        String instructions = text(request.transferInstructions(), 1000);

        if (bankTransferEnabled) {
            if (bankName == null) {
                throw new IllegalArgumentException("Bank name is required when bank transfer is enabled");
            }
            if (holder == null) {
                throw new IllegalArgumentException("Account holder name is required when bank transfer is enabled");
            }
            if (accountNumber == null && iban == null) {
                throw new IllegalArgumentException("Provide an account number or IBAN for bank transfer");
            }
        }

        MerchantPaymentSettingsEntity settings = settingsRepository.findById(merchantId)
                .orElseGet(() -> MerchantPaymentSettingsEntity.builder().merchantId(merchantId).build());
        settings.setCashEnabled(cashEnabled);
        settings.setBankTransferEnabled(bankTransferEnabled);
        settings.setBankName(bankName);
        settings.setAccountHolderName(holder);
        settings.setAccountNumber(accountNumber);
        settings.setIban(iban);
        settings.setTransferInstructions(instructions);

        return response(settingsRepository.save(settings));
    }

    @Transactional(readOnly = true)
    public PublicPaymentOptionsResponse getPublicOptions(String merchantSlug) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        MerchantPaymentSettingsEntity settings = settingsOrDefault(merchant.getId());

        var ezoneConnection = ezonePayConnectionService.findCheckoutReady(merchant.getId());

        return new PublicPaymentOptionsResponse(
                settings.isCashEnabled(),
                settings.isBankTransferEnabled(),
                settings.isBankTransferEnabled() ? settings.getBankName() : null,
                settings.isBankTransferEnabled() ? settings.getAccountHolderName() : null,
                settings.isBankTransferEnabled() ? settings.getAccountNumber() : null,
                settings.isBankTransferEnabled() ? settings.getIban() : null,
                settings.isBankTransferEnabled() ? settings.getTransferInstructions() : null,
                usePaymentService || ezoneConnection.isPresent(),
                ezoneConnection.map(ezonePayConnectionService::enabledOnlinePaymentMethods).orElseGet(java.util.List::of),
                normalizedCurrency(merchant.getCurrencyCode())
        );
    }

    @Transactional(readOnly = true)
    public CheckoutPayment validateCheckout(
            Long merchantId,
            PaymentMethod requestedMethod,
            boolean paymentProofSupplied
    ) {
        PaymentMethod method = requestedMethod == null ? PaymentMethod.Cash : requestedMethod;
        MerchantPaymentSettingsEntity settings = settingsOrDefault(merchantId);

        if (method == PaymentMethod.Cash) {
            if (!settings.isCashEnabled()) {
                throw new IllegalArgumentException("Cash payment is not available for this store");
            }
            if (paymentProofSupplied) {
                throw new IllegalArgumentException("Cash orders must not include a bank transfer proof");
            }
            return new CheckoutPayment(PaymentMethod.Cash, PaymentStatus.Pending);
        }

        if (method == PaymentMethod.BankTransfer) {
            if (!settings.isBankTransferEnabled()) {
                throw new IllegalArgumentException("Bank transfer is not available for this store");
            }
            validatePublicBankDetails(settings);
            return new CheckoutPayment(PaymentMethod.BankTransfer, PaymentStatus.AwaitingReview);
        }

        if (paymentProofSupplied) {
            throw new IllegalArgumentException("Ezone Pay orders must not include a payment-proof upload");
        }
        if (!usePaymentService && !ezonePayConnectionService.checkoutReady(merchantId)) {
            throw new IllegalArgumentException("Ezone Pay is not available for this store");
        }
        return new CheckoutPayment(PaymentMethod.EzonePay, PaymentStatus.Pending);
    }

    private MerchantPaymentSettingsEntity settingsOrDefault(Long merchantId) {
        return settingsRepository.findById(merchantId).orElseGet(() ->
                MerchantPaymentSettingsEntity.builder()
                        .merchantId(merchantId)
                        .cashEnabled(true)
                        .bankTransferEnabled(false)
                        .build()
        );
    }

    private void validatePublicBankDetails(MerchantPaymentSettingsEntity settings) {
        if (blank(settings.getBankName()) || blank(settings.getAccountHolderName())
                || (blank(settings.getAccountNumber()) && blank(settings.getIban()))) {
            throw new IllegalStateException("Bank transfer is not fully configured for this store");
        }
    }

    private MerchantPaymentSettingsResponse response(MerchantPaymentSettingsEntity settings) {
        return new MerchantPaymentSettingsResponse(
                settings.isCashEnabled(),
                settings.isBankTransferEnabled(),
                settings.getBankName(),
                settings.getAccountHolderName(),
                settings.getAccountNumber(),
                settings.getIban(),
                settings.getTransferInstructions(),
                settings.getUpdatedAt()
        );
    }

    private void requireAdministrator(Long merchantId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));
        MembershipEntity membership = membershipRepository
                .findByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active)
                .orElseThrow(() -> new MerchantAccessDeniedException("You do not have access to this merchant"));

        if (membership.getRole() != MerchantRole.Owner && membership.getRole() != MerchantRole.Admin) {
            throw new MerchantAccessDeniedException("Only merchant owners and administrators can manage payment settings");
        }
    }

    private MerchantEntity requireMerchant(Long merchantId) {
        return merchantRepository.findById(merchantId)
                .orElseThrow(() -> new MerchantNotFoundException("Merchant not found"));
    }

    private MerchantEntity resolvePublishedMerchant(String merchantSlug) {
        String normalized = merchantSlug == null ? "" : merchantSlug.trim().toLowerCase(Locale.ROOT);
        if (normalized.isBlank() || normalized.length() > 180
                || !normalized.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) {
            throw unavailable();
        }
        MerchantEntity merchant = merchantRepository.findBySlugIgnoreCase(normalized).orElseThrow(this::unavailable);
        if (!merchantSubscriptionService.isStorefrontAccessAllowed(merchant.getId())) {
            throw unavailable();
        }
        boolean published = storefrontRepository.findByMerchantId(merchant.getId())
                .filter(storefront -> storefront.getStatus() == StorefrontStatus.Published)
                .isPresent();
        if (!published) {
            throw unavailable();
        }
        return merchant;
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "This store does not exist or is not published");
    }

    private String normalizedCurrency(String currency) {
        if (currency == null) {
            return "LYD";
        }
        String normalized = currency.trim().toUpperCase(Locale.ROOT);
        return normalized.matches("[A-Z]{3}") ? normalized : "LYD";
    }

    private String text(String value, int maximumLength) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().replaceAll("\\s+", " ");
        if (normalized.isBlank()) {
            return null;
        }
        if (normalized.length() > maximumLength) {
            throw new IllegalArgumentException("Payment setting value is too long");
        }
        return normalized;
    }

    private String compact(String value, int maximumLength) {
        String normalized = text(value, maximumLength);
        return normalized == null ? null : normalized.replaceAll("\\s+", " ");
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    public record CheckoutPayment(PaymentMethod method, PaymentStatus initialStatus) {
    }
}
