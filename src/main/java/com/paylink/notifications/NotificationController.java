package com.paylink.notifications;

import com.paylink.payment.PaymentActor;
import com.paylink.payment.PaymentActorProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@ConditionalOnBean({NotificationService.class, PaymentActorProvider.class})
@Tag(name = "Notifications", description = "Customer notification inbox, attempt audit, and outage simulator")
public class NotificationController {

    private final NotificationService notificationService;
    private final SimulatedNotificationProvider simulatedProvider;
    private final PaymentActorProvider actors;

    public NotificationController(
            final NotificationService notificationService,
            final SimulatedNotificationProvider simulatedProvider,
            final PaymentActorProvider actors) {
        this.notificationService = notificationService;
        this.simulatedProvider = simulatedProvider;
        this.actors = actors;
    }

    @GetMapping("/notifications/me")
    @Operation(summary = "View notifications sent to the authenticated user")
    public List<NotificationStore.NotificationView> myNotifications() {
        final PaymentActor actor = actors.currentActor();
        return notificationService.listForUser(actor.id());
    }

    @GetMapping("/support/notifications")
    @Operation(summary = "View recent notifications and delivery attempts across all users")
    public List<NotificationStore.NotificationView> recentNotifications() {
        final PaymentActor actor = actors.currentActor();
        if (actor.role() != PaymentActor.Role.SUPPORT && actor.role() != PaymentActor.Role.ADMIN) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Support or Admin role required");
        }
        return notificationService.listRecent();
    }

    @GetMapping("/admin/notifications/provider-fault")
    @Operation(summary = "Inspect simulated notification provider outage status")
    public Map<String, Boolean> getProviderFaultStatus() {
        final PaymentActor actor = actors.currentActor();
        if (actor.role() != PaymentActor.Role.ADMIN) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Admin role required");
        }
        return simulatedProvider.statusSnapshot();
    }

    @PostMapping("/admin/notifications/provider-fault")
    @Operation(summary = "Toggle simulated outage on SMS, PUSH, or EMAIL provider for Hard Case #5 testing")
    public Map<String, Boolean> setProviderFault(@RequestBody final ProviderFaultRequest request) {
        final PaymentActor actor = actors.currentActor();
        if (actor.role() != PaymentActor.Role.ADMIN) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Admin role required");
        }
        final NotificationChannel channel = NotificationChannel.valueOf(
                request.channel().trim().toUpperCase(Locale.ROOT));
        simulatedProvider.setChannelDown(channel, request.down());
        return simulatedProvider.statusSnapshot();
    }

    public record ProviderFaultRequest(String channel, boolean down) {
    }
}
