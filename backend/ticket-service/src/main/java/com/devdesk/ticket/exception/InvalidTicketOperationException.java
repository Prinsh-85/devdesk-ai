package com.devdesk.ticket.exception;

public class InvalidTicketOperationException extends RuntimeException {
    public InvalidTicketOperationException(String message) {
        super(message);
    }
}
