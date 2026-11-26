package com.nexora.service;

import com.nexora.entity.User;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.UserRepository;
import com.nexora.util.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves the user behind a business operation. Operations run without a signed-in user (seed data, scheduled
 * jobs) are attributed to the disabled "system" account, so every ledger row still has a responsible user.
 */
@Service
public class CurrentUserService {

    public static final String SYSTEM_USERNAME = "system";

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public User current() {
        String username = SecurityUtils.currentUsername().orElse(SYSTEM_USERNAME);
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("The signed-in user does not exist."));
    }
}
