package com.platform.name.Controller;

import com.platform.name.Buisness.Exceptions.Integration.EzonePayIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

@RestControllerAdvice(assignableTypes = {
        EzonePayIntegrationController.class,
        EzonePayWebhookController.class,
        EzonePayPublicPaymentController.class,
        PublicOrderController.class
})
public class EzonePayIntegrationExceptionHandler {
    @ExceptionHandler(EzonePayIntegrationException.class)
    public ResponseEntity<EzonePayErrorResponse> handle(
            EzonePayIntegrationException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;
        String message = exception.getReason();
        if (message == null || message.isBlank()) message = "Ezone Pay could not complete the request";
        return ResponseEntity.status(status).body(new EzonePayErrorResponse(
                exception.getErrorCode(),
                message,
                status.value(),
                Instant.now(),
                request.getRequestURI()
        ));
    }
}
