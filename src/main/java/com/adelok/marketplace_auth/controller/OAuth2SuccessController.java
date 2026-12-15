package com.adelok.marketplace_auth.controller;

import com.adelok.marketplace_auth.dto.LoginResponse;
import com.adelok.marketplace_auth.service.AuthService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OAuth2SuccessController {
    private final AuthService authService;

    public OAuth2SuccessController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/oauth-success")
    public ResponseEntity<Void> oauthSuccess(@AuthenticationPrincipal OAuth2User oauth2User) {
        if (oauth2User == null) {
            throw new IllegalStateException("No OAuth2 user found");
        }

        String steamId = null;
        Object subAttr = oauth2User.getAttribute("sub");
        Object steamIdAttr = oauth2User.getAttribute("steamid");
        Object idAttr = oauth2User.getAttribute("id");
        if (subAttr != null) {
            steamId = subAttr.toString();
        } else if (steamIdAttr != null) {
            steamId = steamIdAttr.toString();
        } else if (idAttr != null) {
            steamId = idAttr.toString();
        }
        if (steamId == null) {
            throw new IllegalStateException("Steam ID is null");
        }

        LoginResponse response = authService.loginOrRegisterBySteamId(steamId);

        ResponseCookie accessTokenCookie = ResponseCookie.from("jwt", response.accessToken())
                .httpOnly(true)
                .secure(false)
                .path("/")
                .maxAge(24 * 60 * 60) // 1 день
                .sameSite("Lax")
                .build();

        ResponseCookie refreshTokenCookie = ResponseCookie.from("refresh_token", response.refreshToken())
                .httpOnly(true)
                .secure(false)
                .path("/")
                .maxAge(7 * 24 * 60 * 60)
                .sameSite("Lax")
                .build();

        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.SET_COOKIE, accessTokenCookie.toString())
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookie.toString())
                .header(HttpHeaders.LOCATION, "http://localhost:5173/")
                .build();
    }
}