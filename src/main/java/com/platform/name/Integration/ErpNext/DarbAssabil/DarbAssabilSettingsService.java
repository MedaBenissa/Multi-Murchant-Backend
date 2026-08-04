package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilPaymentBy;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilSettingsResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.UpdateDarbAssabilSettingsRequest;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilSettingsEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilSettingsRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

@Service
public class DarbAssabilSettingsService {
    private final DarbAssabilMerchantAccessService accessService;
    private final DarbAssabilConnectionService connectionService;
    private final DarbAssabilSettingsRepository settingsRepository;

    public DarbAssabilSettingsService(
            DarbAssabilMerchantAccessService accessService,
            DarbAssabilConnectionService connectionService,
            DarbAssabilSettingsRepository settingsRepository
    ) {
        this.accessService = accessService;
        this.connectionService = connectionService;
        this.settingsRepository = settingsRepository;
    }

    @Transactional(readOnly = true)
    public Optional<DarbAssabilSettingsResponse> find(
            Long merchantId,
            String authProviderSubject
    ) {
        accessService.requireIntegrationAdministrator(
                merchantId,
                authProviderSubject
        );
        connectionService.requireConnection(merchantId);

        return settingsRepository.findByMerchantId(merchantId)
                .map(this::toResponse);
    }

    @Transactional
    public DarbAssabilSettingsResponse update(
            Long merchantId,
            String authProviderSubject,
            UpdateDarbAssabilSettingsRequest request
    ) {
        accessService.requireIntegrationAdministrator(
                merchantId,
                authProviderSubject
        );
        connectionService.requireConnection(merchantId);
        validateCoordinates(
                request.originLatitude(),
                request.originLongitude()
        );

        DarbAssabilSettingsEntity settings =
                settingsRepository.findByMerchantId(merchantId)
                        .orElseGet(() ->
                                DarbAssabilSettingsEntity.builder()
                                        .merchantId(merchantId)
                                        .build()
                        );

        settings.setOriginCountryCode(
                request.originCountryCode()
                        .trim()
                        .toUpperCase()
        );
        settings.setOriginCity(request.originCity().trim());
        settings.setOriginArea(request.originArea().trim());
        settings.setOriginAddress(
                blankToNull(request.originAddress())
        );
        settings.setOriginLatitude(request.originLatitude());
        settings.setOriginLongitude(request.originLongitude());

        /*
         * This is the provider's service/rate ObjectId selected by the
         * merchant. It is not shown to customers.
         */
        settings.setDefaultServiceId(
                request.defaultServiceId().trim()
        );

        settings.setDefaultPaymentBy(
                request.defaultPaymentBy() == null
                        ? DarbAssabilPaymentBy.Sender
                        : request.defaultPaymentBy()
        );

        return toResponse(settingsRepository.save(settings));
    }

    private void validateCoordinates(
            BigDecimal latitude,
            BigDecimal longitude
    ) {
        if ((latitude == null) != (longitude == null)) {
            throw new DarbAssabilIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DARB_ASSABIL_ORIGIN",
                    "Origin latitude and longitude must either both be supplied or both be omitted"
            );
        }
    }

    private DarbAssabilSettingsResponse toResponse(
            DarbAssabilSettingsEntity settings
    ) {
        boolean originConfigured =
                notBlank(settings.getOriginCountryCode())
                        && notBlank(settings.getOriginCity())
                        && notBlank(settings.getOriginArea());

        return new DarbAssabilSettingsResponse(
                settings.getId(),
                settings.getMerchantId(),
                settings.getOriginCountryCode(),
                settings.getOriginCity(),
                settings.getOriginArea(),
                settings.getOriginAddress(),
                settings.getOriginLatitude(),
                settings.getOriginLongitude(),
                settings.getDefaultServiceId(),
                settings.getDefaultPaymentBy(),
                originConfigured,
                settings.getCreatedAt(),
                settings.getUpdatedAt()
        );
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank()
                ? null
                : value.trim();
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}