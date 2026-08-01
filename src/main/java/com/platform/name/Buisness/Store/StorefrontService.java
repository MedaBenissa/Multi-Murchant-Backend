package com.platform.name.Buisness.Store;


import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Store.InvalidStorefrontRequestException;
import com.platform.name.Buisness.Exceptions.Store.StorefrontNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Store.*;
import com.platform.name.Domain.Store.StorefrontRR.SaveStorefrontDraftRequest;
import com.platform.name.Domain.Store.StorefrontRR.StorefrontEditorResponse;
import com.platform.name.Domain.Store.StorefrontRR.StorefrontPreviewResponse;
import com.platform.name.Domain.Store.StorefrontRR.StorefrontProductResponse;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontEntity;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;
import com.platform.name.Persistence.Entity.Store.page.StorefrontPageEntity;
import com.platform.name.Persistence.Entity.Store.page.StorefrontPageRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class StorefrontService {

    private final StorefrontRepository storefrontRepository;
    private final StorefrontPageRepository storefrontPageRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final StorefrontConverter storefrontConverter;
    private final StorefrontPageConverter storefrontPageConverter;
    private final StorefrontPresetFactory storefrontPresetFactory;
    private final StorefrontPagePresetFactory storefrontPagePresetFactory;
    private final ObjectMapper objectMapper;
    private static final Set<StorefrontPageType> EDITABLE_PAGE_TYPES = Set.of(
            StorefrontPageType.Home,
            StorefrontPageType.About,
            StorefrontPageType.Contact
    );
    private static final int MAX_PAGE_CONTENT_BYTES = 512_000;
    private static final int MAX_THEME_SETTINGS_BYTES = 512_000;
    private final StorefrontProductReader storefrontProductReader;

    @Transactional
    public Storefront startSetup(Long merchantId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        StorefrontEntity existing = storefrontRepository.findByMerchantId(merchantId).orElse(null);

        if (existing != null) {
            return storefrontConverter.convertToStorefront(existing);
        }

        StorefrontEntity storefront = StorefrontEntity.builder()
                        .merchantId(merchantId)
                        .status(StorefrontStatus.Draft)
                        .setupStatus(StorefrontSetupStatus.InProgress)
                        .draftThemeSettings(new LinkedHashMap<>())
                        .schemaVersion(1)
                        .build();

        return storefrontConverter.convertToStorefront(storefrontRepository.saveAndFlush(storefront));
    }

    @Transactional(readOnly = true)
    public Storefront getStorefront(Long merchantId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        return storefrontConverter.convertToStorefront(findStorefront(merchantId));
    }

    @Transactional
    public Storefront updateSetupSelection(Long merchantId, String authProviderId, StorefrontLayoutPreset layoutPreset, StorefrontThemePreset themePreset
    ) {
        validateMerchantAccess(merchantId, authProviderId);

        StorefrontEntity storefront = findStorefront(merchantId);

        requireSetupInProgress(storefront);

        if (layoutPreset == null && themePreset == null) {
            throw new InvalidStorefrontRequestException("At least one storefront preset must be provided");
        }

        if (layoutPreset != null) {
            storefront.setLayoutPreset(layoutPreset);
        }

        if (themePreset != null && themePreset != storefront.getThemePreset()
        ) {
            storefront.setThemePreset(themePreset);

            storefront.setDraftThemeSettings(storefrontPresetFactory.createThemeSettings(themePreset));
        }

        return storefrontConverter.convertToStorefront(storefrontRepository.save(storefront));
    }

    @Transactional
    public Storefront completeSetup(Long merchantId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        StorefrontEntity storefront = findStorefront(merchantId);

        if (storefront.getSetupStatus() == StorefrontSetupStatus.Ready) {
            return storefrontConverter.convertToStorefront(storefront);
        }

        requireSetupInProgress(storefront);

        if (storefront.getLayoutPreset() == null) {
            throw new InvalidStorefrontRequestException("Storefront layout preset is required");
        }

        if (storefront.getThemePreset() == null) {
            throw new InvalidStorefrontRequestException("Storefront theme preset is required");
        }

        if (storefront.getDraftThemeSettings() == null || storefront.getDraftThemeSettings().isEmpty()) {
            storefront.setDraftThemeSettings(storefrontPresetFactory.createThemeSettings(storefront.getThemePreset()));
        }

        createOrReplaceHomePageDraft(storefront);

        storefront.setSetupStatus(StorefrontSetupStatus.Ready);

        storefront.setSetupCompletedAt(Instant.now());

        storefront.setStatus(StorefrontStatus.Unpublished);

        return storefrontConverter.convertToStorefront(storefrontRepository.save(storefront));
    }

    @Transactional(readOnly = true)
    public StorefrontPreviewResponse getPreview(Long merchantId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        StorefrontEntity storefront = findStorefront(merchantId);

        requireSetupReady(storefront);

        StorefrontPageEntity homePage = findHomePage(storefront.getId());

        return new StorefrontPreviewResponse(
                storefrontConverter.convertToStorefront(storefront),
                storefrontPageConverter.convertToStorefrontPage(homePage)
        );
    }

    @Transactional
    public Storefront publish(Long merchantId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        StorefrontEntity storefront = findStorefront(merchantId);

        requireSetupReady(storefront);

        StorefrontPageEntity homePage = findHomePage(storefront.getId());

        if (homePage.getDraftContent() == null || homePage.getDraftContent().isEmpty()) {
            throw new InvalidStorefrontRequestException("The storefront homepage is empty");
        }

        Instant now = Instant.now();

        storefront.setPublishedThemeSettings(deepCopy(storefront.getDraftThemeSettings()));

        storefront.setStatus(StorefrontStatus.Published);

        storefront.setPublishedAt(now);

        homePage.setPublishedContent(deepCopy(homePage.getDraftContent()));

        homePage.setPublishedAt(now);

        storefrontPageRepository.save(homePage);

        return storefrontConverter.convertToStorefront(storefrontRepository.save(storefront));
    }

    @Transactional
    public Storefront unpublish(Long merchantId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        StorefrontEntity storefront = findStorefront(merchantId);

        requireSetupReady(storefront);

        if (storefront.getStatus() == StorefrontStatus.Unpublished) {
            return storefrontConverter.convertToStorefront(storefront);
        }

        if (storefront.getStatus() != StorefrontStatus.Published) {
            throw new InvalidStorefrontRequestException("Only a published storefront can be unpublished");
        }

        storefront.setStatus(StorefrontStatus.Unpublished);

        return storefrontConverter.convertToStorefront(storefrontRepository.save(storefront));
    }

    @Transactional(readOnly = true)
    public StorefrontEditorResponse getEditor(Long merchantId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        StorefrontEntity storefront = findStorefront(merchantId);

        requireSetupReady(storefront);

        return buildEditorResponse(storefront);
    }

    @Transactional
    public StorefrontEditorResponse saveDraft(Long merchantId, String authProviderId, SaveStorefrontDraftRequest request) {
        validateMerchantAccess(merchantId, authProviderId);

        StorefrontEntity storefront = findStorefront(merchantId);

        requireSetupReady(storefront);

        if (request == null) {
            throw new InvalidStorefrontRequestException("Storefront draft request is required");
        }

        Map<String, Object> draftThemeSettings = request.draftThemeSettings() == null
                        ? new LinkedHashMap<>()
                        : deepCopy(
                        request.draftThemeSettings()
                );

        validateJsonSize(draftThemeSettings, MAX_THEME_SETTINGS_BYTES, "Storefront theme settings are too large");

        storefront.setDraftThemeSettings(draftThemeSettings);

        storefrontRepository.save(storefront);

        List<SaveStorefrontDraftRequest.PageDraft> requestedPages = request.pages();

        if (requestedPages != null) {
            if (requestedPages.size() > EDITABLE_PAGE_TYPES.size()) {
                throw new InvalidStorefrontRequestException("Too many storefront pages were supplied");
            }

            Set<StorefrontPageType> processedTypes = new HashSet<>();

            for (SaveStorefrontDraftRequest.PageDraft pageDraft : requestedPages) {
                if (pageDraft != null && pageDraft.pageType() != null && !processedTypes.add(pageDraft.pageType())) {
                    throw new InvalidStorefrontRequestException("A storefront page was supplied more than once");
                }

                savePageDraft(storefront, pageDraft);
            }
        }

        return buildEditorResponse(storefront);
    }

    @Transactional(readOnly = true)
    public List<StorefrontProductResponse> getStorefrontProducts(Long merchantId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        return storefrontProductReader.findActiveProducts(merchantId
        );
    }

    private void createOrReplaceHomePageDraft(StorefrontEntity storefront) {
        Map<String, Object> homeContent = storefrontPagePresetFactory.createHomePageContent(storefront.getLayoutPreset());

        StorefrontPageEntity homePage = storefrontPageRepository.findByStorefrontIdAndPageType(storefront.getId(), StorefrontPageType.Home)
                        .orElseGet(() ->
                                StorefrontPageEntity.builder()
                                        .storefrontId(storefront.getId())
                                        .pageType(StorefrontPageType.Home)
                                        .slug("")
                                        .title("Home")
                                        .schemaVersion(1)
                                        .build());

        homePage.setDraftContent(homeContent);

        storefrontPageRepository.save(homePage);
    }

    private StorefrontEntity findStorefront(Long merchantId) {
        return storefrontRepository.findByMerchantId(merchantId)
                .orElseThrow(() ->
                        new StorefrontNotFoundException("Storefront not found for merchant " + merchantId)
                );
    }

    private StorefrontPageEntity findHomePage(Long storefrontId) {
        return storefrontPageRepository.findByStorefrontIdAndPageType(storefrontId, StorefrontPageType.Home)
                .orElseThrow(() ->
                        new StorefrontNotFoundException("Storefront homepage not found")
                );
    }

    private void requireSetupInProgress(StorefrontEntity storefront) {
        if (storefront.getSetupStatus() != StorefrontSetupStatus.InProgress) {
            throw new InvalidStorefrontRequestException("The storefront setup has already been completed");
        }
    }

    private void requireSetupReady(StorefrontEntity storefront) {
        if (storefront.getSetupStatus() != StorefrontSetupStatus.Ready) {
            throw new InvalidStorefrontRequestException("The storefront setup is not complete");
        }
    }

    private Map<String, Object> deepCopy(Map<String, Object> source) {
        if (source == null) {
            return null;
        }

        return objectMapper.convertValue(source, new TypeReference<LinkedHashMap<String, Object>>() {});
    }

    private void validateMerchantAccess(Long merchantId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId)
                        .orElseThrow(() ->
                                new UserNotFoundException("User not found")
                        );

        boolean hasAccess = membershipRepository.existsByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active);

        if (!hasAccess) {
            throw new MerchantAccessDeniedException("You do not have access to this merchant");
        }
    }

    private void savePageDraft(StorefrontEntity storefront, SaveStorefrontDraftRequest.PageDraft request) {

        if (request == null || request.pageType() == null || !EDITABLE_PAGE_TYPES.contains(request.pageType())) {
            throw new InvalidStorefrontRequestException("Only Home, About and Contact pages can be edited");
        }

        String canonicalSlug = switch (request.pageType()) {
            case Home -> "";
            case About -> "about";
            case Contact -> "contact";

            default -> throw new InvalidStorefrontRequestException("Unsupported storefront page");
        };

        String defaultTitle = switch (request.pageType()) {
                    case Home -> "Home";
                    case About -> "About";
                    case Contact -> "Contact";
                    default -> "Page";
                };

        String title = request.title() == null ? defaultTitle : request.title().trim();

        if (title.isBlank() || title.length() > 200) {
            throw new InvalidStorefrontRequestException("Storefront page title must contain between 1 and 200 characters");
        }

        Map<String, Object> draftContent = request.draftContent() == null ? new LinkedHashMap<>() : deepCopy(request.draftContent());

        validateJsonSize(draftContent, MAX_PAGE_CONTENT_BYTES, "Storefront page content is too large");

        StorefrontPageEntity page = storefrontPageRepository.findByStorefrontIdAndPageType(storefront.getId(), request.pageType())
                        .orElseGet(() ->
                                StorefrontPageEntity.builder()
                                        .storefrontId(storefront.getId())
                                        .pageType(request.pageType())
                                        .schemaVersion(1)
                                        .build());

        page.setSlug(canonicalSlug);
        page.setTitle(title);
        page.setDraftContent(draftContent);

        storefrontPageRepository.save(page);
    }

    private StorefrontEditorResponse buildEditorResponse(StorefrontEntity storefront) {
        List<StorefrontPage> pages = storefrontPageRepository.findAllByStorefrontIdOrderByIdAsc(storefront.getId())
                        .stream()
                        .map(storefrontPageConverter::convertToStorefrontPage)
                        .toList();

        List<StorefrontProductResponse> products = storefrontProductReader.findActiveProducts(storefront.getMerchantId());

        return new StorefrontEditorResponse(storefrontConverter.convertToStorefront(storefront), pages, products);
    }

    private void validateJsonSize(Map<String, Object> value, int maximumBytes, String errorMessage) {
        try {
            byte[] serialized = objectMapper.writeValueAsBytes(value);

            if (serialized.length > maximumBytes) {
                throw new InvalidStorefrontRequestException(errorMessage);
            }

        } catch (InvalidStorefrontRequestException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new InvalidStorefrontRequestException("Storefront content could not be validated");
        }
    }
}
