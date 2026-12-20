package com.barkwalk.payment.dto;

public final class CheckoutDtos {
    private CheckoutDtos() {}

    public record CheckoutUrlResponse(String url) {}
}
