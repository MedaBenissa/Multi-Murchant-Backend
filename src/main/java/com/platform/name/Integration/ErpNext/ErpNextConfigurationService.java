package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextConfigurationOptionsResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextConnectionResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextReceivingAccountOption;
import com.platform.name.Domain.Integration.ErpNext.RR.UpdateErpNextConfigurationRequest;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;

@Service
public class ErpNextConfigurationService {
    private final ErpNextMerchantAccessService accessService;
    private final ErpNextConnectionStore connectionStore;
    private final ErpNextTokenService tokenService;
    private final ErpNextClient client;
    private final ErpNextOrderSyncQueue orderSyncQueue;

    public ErpNextConfigurationService(
            ErpNextMerchantAccessService accessService,
            ErpNextConnectionStore connectionStore,
            ErpNextTokenService tokenService,
            ErpNextClient client,
            ErpNextOrderSyncQueue orderSyncQueue
    ) {
        this.accessService = accessService;
        this.connectionStore = connectionStore;
        this.tokenService = tokenService;
        this.client = client;
        this.orderSyncQueue = orderSyncQueue;
    }

    public ErpNextConfigurationOptionsResponse options(Long merchantId, String subject) {
        accessService.requireIntegrationAdministrator(merchantId, subject);
        ErpNextConnectionEntity connection = connection(merchantId);
        return client.fetchConfigurationOptions(
                URI.create(connection.getBaseUrl()),
                tokenService.validAccessToken(connection)
        );
    }

    public ErpNextConnectionResponse update(
            Long merchantId,
            String subject,
            UpdateErpNextConfigurationRequest request
    ) {
        accessService.requireIntegrationAdministrator(merchantId, subject);
        ErpNextConnectionEntity connection = connection(merchantId);
        String company = request.company().trim();
        String warehouse = request.warehouse().trim();
        String paymentMode = request.modeOfPayment().trim();
        String receivingAccount = request.receivingAccount().trim();
        ErpNextConfigurationOptionsResponse options = client.fetchConfigurationOptions(
                URI.create(connection.getBaseUrl()),
                tokenService.validAccessToken(connection)
        );
        boolean validWarehouse = options.warehouses().stream()
                .anyMatch(option -> option.company().equals(company) && option.name().equals(warehouse));
        if (!validWarehouse) {
            throw new ErpNextIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "ERPNEXT_INVALID_CONFIGURATION",
                    "Select an active ERPNext warehouse that belongs to the selected company"
            );
        }
        if (!options.modesOfPayment().contains(paymentMode)) {
            throw new ErpNextIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "ERPNEXT_INVALID_PAYMENT_MODE",
                    "Select an ERPNext mode of payment available to the connected account"
            );
        }
        ErpNextReceivingAccountOption account = options.receivingAccounts().stream()
                .filter(option -> option.company().equals(company) && option.name().equals(receivingAccount))
                .findFirst()
                .orElseThrow(() -> new ErpNextIntegrationException(
                        HttpStatus.BAD_REQUEST,
                        "ERPNEXT_INVALID_RECEIVING_ACCOUNT",
                        "Select an active ERPNext bank or cash account that belongs to the selected company"
                ));
        if (!"Bank".equals(account.accountType()) && !"Cash".equals(account.accountType())) {
            throw new ErpNextIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "ERPNEXT_INVALID_RECEIVING_ACCOUNT",
                    "ERPNext payments can only be received into an active bank or cash account"
            );
        }
        ErpNextConnectionEntity saved = connectionStore.updateConfiguration(
                connection, company, warehouse, paymentMode, receivingAccount, account.accountCurrency()
        );
        orderSyncQueue.retryConfigurationFailures(merchantId);
        return response(saved);
    }

    private ErpNextConnectionEntity connection(Long merchantId) {
        return connectionStore.find(merchantId).orElseThrow(() -> new ErpNextIntegrationException(
                HttpStatus.NOT_FOUND,
                "ERPNEXT_NOT_CONNECTED",
                "ERPNext is not connected for this merchant"
        ));
    }

    private ErpNextConnectionResponse response(ErpNextConnectionEntity connection) {
        return new ErpNextConnectionResponse(
                connection.getId(),
                connection.getMerchantId(),
                connection.getBaseUrl(),
                connection.getStatus(),
                connection.getRemoteUserEmail(),
                connection.getRemoteUserName(),
                connection.getSelectedCompany(),
                connection.getSelectedWarehouse(),
                connection.getSelectedPaymentMode(),
                connection.getSelectedReceivingAccount(),
                connection.getAccessTokenExpiresAt(),
                connection.getLastVerifiedAt(),
                connection.getLastSyncAt(),
                connection.getCreatedAt(),
                connection.getUpdatedAt()
        );
    }
}
