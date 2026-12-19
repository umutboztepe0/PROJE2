package com.shop.service;

import com.shop.dto.UserResponse;

public interface UserService {

    UserResponse getByUsername(String username);
}
