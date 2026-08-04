package com.platform.name.Domain.Order;

import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentCreationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@AllArgsConstructor
@Builder
public class OrderShipment {
    private String provider;
    private DarbAssabilShipmentCreationStatus status;
    private String remoteShipmentId;
    private String remoteReference;
    private String remoteStatus;
    private Integer attemptCount;
    private String lastErrorCode;
    private String lastErrorMessage;
    private Instant createdAt;
    private Instant updatedAt;
}
