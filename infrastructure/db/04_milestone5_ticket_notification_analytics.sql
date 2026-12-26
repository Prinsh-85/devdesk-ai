-- Milestone 5: Schema tables & indexes for ticket_schema, notification_schema, and analytics_schema
-- Idempotent DDL script for devdesk_db (also compatible with Hibernate ddl-auto=update).

-- ============================================================================
-- ticket_schema
-- ============================================================================
CREATE TABLE IF NOT EXISTS ticket_schema.tickets (
    id              uuid                        NOT NULL,
    tenant_id       uuid                        NOT NULL,
    ticket_number   character varying(40)       NOT NULL,
    title           character varying(200)      NOT NULL,
    description     text                        NOT NULL,
    category        character varying(80)       NOT NULL,
    priority        character varying(20)       NOT NULL,
    status          character varying(30)       NOT NULL,
    created_by      uuid                        NOT NULL,
    assigned_to     uuid,
    resolution_note text,
    resolved_at     timestamp(6) with time zone,
    created_at      timestamp(6) with time zone NOT NULL,
    updated_at      timestamp(6) with time zone NOT NULL,
    CONSTRAINT tickets_pkey PRIMARY KEY (id),
    CONSTRAINT uk_tickets_tenant_number UNIQUE (tenant_id, ticket_number)
);

CREATE INDEX IF NOT EXISTS idx_tickets_tenant_created
    ON ticket_schema.tickets USING btree (tenant_id, created_at);

CREATE INDEX IF NOT EXISTS idx_tickets_tenant_creator
    ON ticket_schema.tickets USING btree (tenant_id, created_by, created_at);

CREATE INDEX IF NOT EXISTS idx_tickets_tenant_assignee
    ON ticket_schema.tickets USING btree (tenant_id, assigned_to, status);

CREATE TABLE IF NOT EXISTS ticket_schema.ticket_comments (
    id            uuid                        NOT NULL,
    tenant_id     uuid                        NOT NULL,
    ticket_id     uuid                        NOT NULL,
    author_id     uuid                        NOT NULL,
    author_email  character varying(255),
    body          text                        NOT NULL,
    internal_note boolean                     NOT NULL DEFAULT false,
    created_at    timestamp(6) with time zone NOT NULL,
    CONSTRAINT ticket_comments_pkey PRIMARY KEY (id),
    CONSTRAINT fk_ticket_comments_ticket FOREIGN KEY (ticket_id)
        REFERENCES ticket_schema.tickets(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_ticket_comments_tenant_ticket
    ON ticket_schema.ticket_comments USING btree (tenant_id, ticket_id, created_at);

-- ============================================================================
-- notification_schema
-- ============================================================================
CREATE TABLE IF NOT EXISTS notification_schema.notifications (
    id                uuid                        NOT NULL,
    tenant_id         uuid                        NOT NULL,
    recipient_user_id uuid                        NOT NULL,
    type              character varying(50)       NOT NULL,
    title             character varying(200)      NOT NULL,
    message           text                        NOT NULL,
    reference_id      uuid,
    reference_type    character varying(40),
    event_key         character varying(180)      NOT NULL,
    is_read           boolean                     NOT NULL DEFAULT false,
    read_at           timestamp(6) with time zone,
    created_at        timestamp(6) with time zone NOT NULL,
    CONSTRAINT notifications_pkey PRIMARY KEY (id),
    CONSTRAINT uk_notifications_event_key UNIQUE (event_key)
);

CREATE INDEX IF NOT EXISTS idx_notifications_tenant_recipient_read
    ON notification_schema.notifications USING btree (tenant_id, recipient_user_id, is_read, created_at);

-- ============================================================================
-- analytics_schema
-- ============================================================================
CREATE TABLE IF NOT EXISTS analytics_schema.ticket_metric_records (
    ticket_id   uuid                        NOT NULL,
    tenant_id   uuid                        NOT NULL,
    priority    character varying(20)       NOT NULL,
    category    character varying(80)       NOT NULL,
    status      character varying(30)       NOT NULL,
    created_by  uuid                        NOT NULL,
    assigned_to uuid,
    created_at  timestamp(6) with time zone NOT NULL,
    resolved_at timestamp(6) with time zone,
    updated_at  timestamp(6) with time zone NOT NULL,
    CONSTRAINT ticket_metric_records_pkey PRIMARY KEY (ticket_id)
);

CREATE INDEX IF NOT EXISTS idx_ticket_metrics_tenant_status
    ON analytics_schema.ticket_metric_records USING btree (tenant_id, status);

CREATE TABLE IF NOT EXISTS analytics_schema.document_metric_records (
    document_id  uuid                        NOT NULL,
    tenant_id    uuid                        NOT NULL,
    content_type character varying(150),
    file_size    bigint                      NOT NULL DEFAULT 0,
    deleted      boolean                     NOT NULL DEFAULT false,
    uploaded_at  timestamp(6) with time zone NOT NULL,
    deleted_at   timestamp(6) with time zone,
    CONSTRAINT document_metric_records_pkey PRIMARY KEY (document_id)
);

CREATE INDEX IF NOT EXISTS idx_doc_metrics_tenant_deleted
    ON analytics_schema.document_metric_records USING btree (tenant_id, deleted);
