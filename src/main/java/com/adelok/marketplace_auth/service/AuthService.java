package com.adelok.marketplace_auth.service;

import com.adelok.marketplace_auth.client.WalletClient;
import com.adelok.marketplace_auth.dto.LoginResponse;
import com.adelok.marketplace_auth.dto.RefreshResponse;
import com.adelok.marketplace_auth.dto.UserResponse;
import com.adelok.marketplace_auth.entity.RefreshToken;
import com.adelok.marketplace_auth.entity.User;
import com.adelok.marketplace_auth.repository.UserRepository;
import com.adelok.marketplace_auth.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final WalletClient walletClient;

    @Transactional
    public LoginResponse loginOrRegisterBySteamId(String steamId) {
        if (steamId == null || steamId.isBlank()) throw new IllegalArgumentException("steamid is required");

        boolean isNewUser = false;
        User user = userRepository.findBySteamId(steamId).orElse(null);
        if (user == null) {
            user = userRepository.saveAndFlush(User.builder().steamId(steamId).build());
            isNewUser = true;
        }

        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.create(user);

        if (isNewUser) {
            try {
                walletClient.createWallet("Bearer " + accessToken);
            } catch (Exception e) {
                log.error("Failed to create wallet for user {}", user.getId(), e);
            }
        }

        UserResponse userResponse = new UserResponse(user.getId(), user.getSteamId(), user.getRole(), user.getTradeLink());
        return new LoginResponse(accessToken, refreshToken, userResponse);
    }

    @Transactional(readOnly = true)
    public RefreshResponse refresh(String refreshToken) {
        RefreshToken token = refreshTokenService.validate(refreshToken);
        User user = token.getUser();
        String access = jwtService.generateAccessToken(user);
        return new RefreshResponse(access);
    }

    @Transactional
    public UserResponse updateTradeLink(User user, String tradeLink) {
        user.setTradeLink(tradeLink);
        userRepository.save(user);
        return new UserResponse(user.getId(), user.getSteamId(), user.getRole(), user.getTradeLink());
    }

    @Transactional
    public void logout(String refreshToken) {
        refreshTokenService.revoke(refreshToken);
    }
}
