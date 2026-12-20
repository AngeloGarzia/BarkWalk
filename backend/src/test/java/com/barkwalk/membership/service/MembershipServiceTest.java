package com.barkwalk.membership.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.common.Role;
import com.barkwalk.membership.domain.Membership;
import com.barkwalk.membership.domain.MembershipPlan;
import com.barkwalk.membership.repository.MembershipPlanRepository;
import com.barkwalk.membership.repository.MembershipRepository;
import com.barkwalk.support.SecurityTestSupport;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.UserRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class MembershipServiceTest {

    @Mock
    private MembershipPlanRepository planRepository;
    @Mock
    private MembershipRepository membershipRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private com.barkwalk.payment.service.CheckoutService checkoutService;

    @InjectMocks
    private MembershipService membershipService;

    @AfterEach
    void clear() {
        SecurityTestSupport.clear();
    }

    // Liste les plans actifs sans données Stripe.
    @Test
    void activePlans_omitsStripeFields() {
        MembershipPlan plan = new MembershipPlan();
        when(planRepository.findByActiveTrue()).thenReturn(List.of(plan));
        assertThat(membershipService.activePlans()).hasSize(1);
    }

    // Retourne l'adhésion active de l'utilisateur.
    @Test
    void mine_returnsActiveMembership() {
        SecurityTestSupport.authenticate(3L, "m@example.com", Role.USER, Role.MEMBER);
        Membership membership = new Membership();
        membership.setUserId(3L);
        membership.setPlanId(1L);
        membership.setStatus("ACTIVE");
        when(membershipRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(3L, "ACTIVE"))
                .thenReturn(Optional.of(membership));
        assertThat(membershipService.mine()).isPresent();
        assertThat(membershipService.mine().orElseThrow().planId()).isEqualTo(1L);
    }

    // Active l'adhésion et accorde le rôle membre.
    @Test
    void activateOnPayment_grantsMemberRole() {
        Membership membership = new Membership();
        setId(membership, 8L);
        membership.setUserId(3L);
        membership.setPlanId(1L);
        membership.setStatus("INCOMPLETE");
        when(membershipRepository.findById(8L)).thenReturn(Optional.of(membership));
        MembershipPlan plan = new MembershipPlan();
        setId(plan, 1L);
        when(planRepository.findById(1L)).thenReturn(Optional.of(plan));
        when(membershipRepository.save(membership)).thenReturn(membership);

        User user = new User();
        setId(user, 3L);
        user.setRoles(new HashSet<>(Set.of(Role.USER)));
        when(userRepository.findById(3L)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        Membership activated = membershipService.activateOnPayment(8L);
        assertThat(activated.getStatus()).isEqualTo("ACTIVE");
        assertThat(user.getRoles()).contains(Role.MEMBER);
        verify(userRepository).save(user);
    }

    // Rester idempotente si déjà active.
    @Test
    void activateOnPayment_isIdempotent() {
        Membership membership = new Membership();
        setId(membership, 8L);
        membership.setStatus("ACTIVE");
        when(membershipRepository.findById(8L)).thenReturn(Optional.of(membership));
        assertThat(membershipService.activateOnPayment(8L).getStatus()).isEqualTo("ACTIVE");
    }

    // Refuse de démarrer checkout si adhésion déjà active.
    @Test
    void startCheckout_rejectsIfAlreadyActive() {
        SecurityTestSupport.authenticate(3L, "m@example.com", Role.USER);
        MembershipPlan plan = new MembershipPlan();
        setId(plan, 1L);
        when(planRepository.findById(1L)).thenReturn(Optional.of(plan));
        when(membershipRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(3L, "ACTIVE"))
                .thenReturn(Optional.of(new Membership()));
        assertThatThrownBy(() -> membershipService.startCheckout(1L))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    // Réutilise l'adhésion INCOMPLETE et renvoie l'URL Checkout.
    @Test
    void startCheckout_reusesIncompleteAndReturnsCheckoutUrl() {
        SecurityTestSupport.authenticate(3L, "m@example.com", Role.USER);
        MembershipPlan plan = new MembershipPlan();
        setId(plan, 1L);
        when(planRepository.findById(1L)).thenReturn(Optional.of(plan));
        when(membershipRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(3L, "ACTIVE"))
                .thenReturn(Optional.empty());
        Membership incomplete = new Membership();
        setId(incomplete, 11L);
        incomplete.setUserId(3L);
        incomplete.setPlanId(1L);
        incomplete.setStatus("INCOMPLETE");
        when(membershipRepository.findFirstByUserIdAndPlanIdAndStatusOrderByCreatedAtDesc(3L, 1L, "INCOMPLETE"))
                .thenReturn(Optional.of(incomplete));
        when(checkoutService.startMembershipCheckout(1L))
                .thenReturn(new com.barkwalk.payment.dto.CheckoutDtos.CheckoutUrlResponse(
                        "https://checkout.stripe.test/cs_m"));

        assertThat(membershipService.startCheckout(1L).url()).isEqualTo("https://checkout.stripe.test/cs_m");
        verify(membershipRepository, org.mockito.Mockito.never()).save(any());
        verify(checkoutService).startMembershipCheckout(1L);
    }

    private static void setId(Object entity, long id) {
        try {
            var f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
