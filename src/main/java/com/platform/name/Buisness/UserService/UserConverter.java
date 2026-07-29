package com.platform.name.Buisness.UserService;

import com.platform.name.Domain.User;
import com.platform.name.Persistence.Entity.UserEntity;

public final class UserConverter {

    private UserConverter() {
    }

    public static User convertToUser(UserEntity userEntity) {
        return User.builder()
                .id(userEntity.getId())
                .email(userEntity.getEmail())
                .firstName(userEntity.getFirstName())
                .lastName(userEntity.getLastName())
                .phoneNumber(userEntity.getPhoneNumber())
                .role(userEntity.getRole())
                .status(userEntity.getStatus())
                .build();
    }
}