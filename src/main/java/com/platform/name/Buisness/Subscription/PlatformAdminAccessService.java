package com.platform.name.Buisness.Subscription;

import com.platform.name.Domain.UserRole;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class PlatformAdminAccessService {
    private final UserRepository userRepository;

    public UserEntity requirePlatformAdmin(String authProviderSubject) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderSubject)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Platform administrator access is required"));
        if (user.getRole() != UserRole.PlatformAdmin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Platform administrator access is required");
        }
        return user;
    }
}
