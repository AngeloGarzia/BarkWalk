package com.barkwalk.membership.web;

import com.barkwalk.membership.dto.MembershipDtos.MembershipResponse;
import com.barkwalk.membership.dto.MembershipDtos.PlanResponse;
import com.barkwalk.membership.service.MembershipService;
import com.barkwalk.payment.dto.CheckoutDtos.CheckoutUrlResponse;
import com.barkwalk.payment.service.CheckoutService;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/memberships")
public class MembershipController {
    private final MembershipService membershipService;
    private final CheckoutService checkoutService;

    public MembershipController(MembershipService membershipService, CheckoutService checkoutService) {
        this.membershipService = membershipService;
        this.checkoutService = checkoutService;
    }

    public record CheckoutBody(@NotNull Long planId) {}

    @GetMapping("/plans")
    public List<PlanResponse> plans() {
        return membershipService.activePlans();
    }

    @GetMapping("/me")
    public Optional<MembershipResponse> mine() {
        return membershipService.mine();
    }

    @GetMapping("/{id}")
    public MembershipResponse mineOne(@PathVariable Long id) {
        return membershipService.mineOne(id);
    }

    @PostMapping("/checkout")
    public CheckoutUrlResponse checkout(@RequestBody CheckoutBody body) {
        return checkoutService.startMembershipCheckout(body.planId());
    }

    @PostMapping("/{id}/cancel")
    public MembershipResponse cancel(@PathVariable Long id) {
        return membershipService.cancel(id);
    }
}
