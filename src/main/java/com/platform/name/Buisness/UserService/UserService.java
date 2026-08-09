package com.platform.name.Buisness.UserService;

import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.User;
import com.platform.name.Domain.UserRole;
import com.platform.name.Config.Subscription.PlatformSubscriptionProperties;
import com.platform.name.Domain.UserRR.CreateUserRequest;
import com.platform.name.Domain.UserRR.CreateUserResponse;
import com.platform.name.Domain.UserRR.GetUsersResponse;
import com.platform.name.Domain.UserRR.UpdateUserRequest;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final PlatformSubscriptionProperties subscriptionProperties;

    @Transactional
    public CreateUserResponse createUser(
            String authProviderId,
            CreateUserRequest request
    ) {
        UserEntity user = userRepository
                .findByAuthProviderId(authProviderId)
                .orElseGet(() -> {
                    UserEntity newUser = UserEntity.builder()
                            .authProviderId(authProviderId)
                            .email(normalize(request.getEmail()))
                            .firstName(normalize(request.getFirstName()))
                            .lastName(normalize(request.getLastName()))
                            .phoneNumber(normalize(request.getPhoneNumber()))
                            .role(isBootstrapPlatformAdmin(authProviderId) ? UserRole.PlatformAdmin : UserRole.User)
                            .build();

                    return userRepository.save(newUser);
                });

        if (isBootstrapPlatformAdmin(authProviderId) && user.getRole() != UserRole.PlatformAdmin) {
            user.setRole(UserRole.PlatformAdmin);
        }

        return CreateUserResponse.builder()
                .id(user.getId())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .email(user.getEmail())
                .phoneNumber(user.getPhoneNumber())
                .status(user.getStatus())
                .role(user.getRole())
                .build();
    }

    public User getCurrentUser(String authProviderId) {
        return UserConverter.convertToUser(
                findUserByAuthProviderId(authProviderId)
        );
    }

    public GetUsersResponse getUsers() {
        List<User> users = userRepository.findAll()
                .stream()
                .map(UserConverter::convertToUser)
                .toList();

        return GetUsersResponse.builder()
                .users(users)
                .build();
    }

    @Transactional
    public void updateCurrentUser(
            String authProviderId,
            UpdateUserRequest request
    ) {
        UserEntity user = findUserByAuthProviderId(authProviderId);

        updateUserFields(request, user);
    }

    @Transactional
    public void deleteCurrentUser(String authProviderId) {
        UserEntity user = findUserByAuthProviderId(authProviderId);

        userRepository.delete(user);
    }

    private UserEntity findUserByAuthProviderId(
            String authProviderId
    ) {
        return userRepository
                .findByAuthProviderId(authProviderId)
                .orElseThrow(() ->
                        new UserNotFoundException("User not found")
                );
    }

    private void updateUserFields(
            UpdateUserRequest request,
            UserEntity user
    ) {
        if (request.getFirstName() != null) {
            String firstName =
                    normalize(request.getFirstName());

            if (firstName == null) {
                throw new IllegalArgumentException(
                        "First name cannot be empty"
                );
            }

            user.setFirstName(firstName);
        }

        if (request.getLastName() != null) {
            String lastName =
                    normalize(request.getLastName());

            if (lastName == null) {
                throw new IllegalArgumentException(
                        "Last name cannot be empty"
                );
            }

            user.setLastName(lastName);
        }

        if (request.getPhoneNumber() != null) {
            user.setPhoneNumber(
                    normalize(request.getPhoneNumber())
            );
        }
    }

    private String normalize(String value) {
        if (value == null) {
            return null;
        }

        String normalized = value.trim();

        return normalized.isEmpty() ? null : normalized;
    }

    private boolean isBootstrapPlatformAdmin(String subject) {
        if (subject == null || subject.isBlank()) return false;
        String configured = subscriptionProperties.getAdminBootstrapClerkSubjects();
        if (configured == null || configured.isBlank()) return false;
        return java.util.Arrays.stream(configured.split(","))
                .map(String::trim).anyMatch(subject::equals);
    }
}
