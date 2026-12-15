package com.adelok.marketplace_auth.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "marketplace-wallet")
public interface WalletClient {
    @PostMapping("/user")
    void createWallet(@RequestHeader("Authorization") String authorization);
}
