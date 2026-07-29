package com.platform.name.Domain.UserRR;


import com.platform.name.Domain.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
@AllArgsConstructor
public class GetUsersResponse {
    private List<User> users;
}
