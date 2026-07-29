package com.platform.name.Domain.UserRR;


import com.platform.name.Domain.UserRole;
import com.platform.name.Domain.UserStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

@Data
@AllArgsConstructor
@Builder
public class CreateUserResponse {
    private Long id;

    private String firstName;

    private String lastName;

    private String email;

    private String phoneNumber;

    private UserStatus status;

    private UserRole role;
}
