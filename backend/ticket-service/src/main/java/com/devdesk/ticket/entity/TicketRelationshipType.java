package com.devdesk.ticket.entity;

/**
 * Supported relationship types between two support tickets in the same tenant.
 */
public enum TicketRelationshipType {
    RELATES_TO,
    DUPLICATES,
    CAUSED_BY,
    BLOCKS,
    DEPENDS_ON,
    FOLLOW_UP
}
