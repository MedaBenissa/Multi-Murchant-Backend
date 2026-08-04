package com.platform.name.Domain.Integration.ErpNext.RR;

import java.util.List;

public record ErpNextConfigurationOptionsResponse(
        List<String> companies,
        List<ErpNextWarehouseOption> warehouses,
        List<String> modesOfPayment,
        List<ErpNextReceivingAccountOption> receivingAccounts
) {
}
