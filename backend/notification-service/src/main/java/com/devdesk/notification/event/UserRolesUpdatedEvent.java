package com.devdesk.notification.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserRolesUpdatedEvent(
        UUID userId,
        UUID tenantId,
        List<String> roles,
        long tokenVersion,
        Instant updatedAt
) {
}
