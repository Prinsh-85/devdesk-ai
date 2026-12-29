package com.devdesk.ticket.exception;

/**
 * Thrown when any mutation, assignment, reopen, or comment operation targets a permanently CLOSED ticket.
 */
public class TicketClosedException extends RuntimeException {

    public static final String ERROR_CODE = "TICKET_ALREADY_CLOSED";

    public TicketClosedException(String message) {
        super(message);
    }

    public String getErrorCode() {
        return ERROR_CODE;
    }
}
