package com.platform.name.Controller;

import com.platform.name.Buisness.UserService.UserService;
import com.platform.name.Domain.User;
import com.platform.name.Domain.UserRR.CreateUserRequest;
import com.platform.name.Domain.UserRR.CreateUserResponse;
import com.platform.name.Domain.UserRR.UpdateUserRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
@CrossOrigin(origins = "http://localhost:5173")
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    public ResponseEntity<User> getCurrentUser(
            @AuthenticationPrincipal Jwt jwt
    ) {
        User user = userService.getCurrentUser(
                jwt.getSubject()
        );

        return ResponseEntity.ok(user);
    }

    @PutMapping("/me")
    public ResponseEntity<CreateUserResponse> createCurrentUser(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody CreateUserRequest request
    ) {
        CreateUserResponse response = userService.createUser(
                jwt.getSubject(),
                request
        );

        return ResponseEntity.ok(response);
    }

    @PatchMapping("/me")
    public ResponseEntity<Void> updateCurrentUser(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody UpdateUserRequest request
    ) {
        userService.updateCurrentUser(
                jwt.getSubject(),
                request
        );

        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/me")
    public ResponseEntity<Void> deleteCurrentUser(
            @AuthenticationPrincipal Jwt jwt
    ) {
        userService.deleteCurrentUser(
                jwt.getSubject()
        );

        return ResponseEntity.noContent().build();
    }
}