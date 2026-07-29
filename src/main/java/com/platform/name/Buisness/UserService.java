package com.platform.name.Buisness;

import com.platform.name.Buisness.Exceptions.UserNotFoundException;
import com.platform.name.Domain.User;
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
                            .build();

                    return userRepository.save(newUser);
                });

        return CreateUserResponse.builder()
                .id(user.getId())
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
            user.setFirstName(request.getFirstName().trim());
        }

        if (request.getLastName() != null) {
            user.setLastName(request.getLastName().trim());
        }

        if (request.getPhoneNumber() != null) {
            user.setPhoneNumber(request.getPhoneNumber().trim());
        }
    }

    private String normalize(String value) {
        if (value == null) {
            return null;
        }

        String normalized = value.trim();

        return normalized.isEmpty() ? null : normalized;
    }
}