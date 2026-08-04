package com.platform.name.Integration.ErpNext;

import java.util.List;

public record ErpNextRemoteProfile(
        String subject,
        String email,
        String name,
        String issuer,
        List<String> roles
) {
}
