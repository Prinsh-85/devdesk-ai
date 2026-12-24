-- Milestone 2: Initialize shared multi-tenant database (devdesk_db)
-- Creates required PostgreSQL extensions, 6 service-owned schemas, and baseline tables
-- matching current document-service and rag-service schemas before tenant_id evolution.

CREATE EXTENSION IF NOT EXISTS vector SCHEMA public;
CREATE EXTENSION IF NOT EXISTS hstore SCHEMA public;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp" SCHEMA public;

CREATE SCHEMA IF NOT EXISTS auth_schema;
CREATE SCHEMA IF NOT EXISTS document_schema;
CREATE SCHEMA IF NOT EXISTS rag_schema;
CREATE SCHEMA IF NOT EXISTS ticket_schema;
CREATE SCHEMA IF NOT EXISTS analytics_schema;
CREATE SCHEMA IF NOT EXISTS notification_schema;

REVOKE ALL ON SCHEMA auth_schema FROM PUBLIC;
REVOKE ALL ON SCHEMA document_schema FROM PUBLIC;
REVOKE ALL ON SCHEMA rag_schema FROM PUBLIC;
REVOKE ALL ON SCHEMA ticket_schema FROM PUBLIC;
REVOKE ALL ON SCHEMA analytics_schema FROM PUBLIC;
REVOKE ALL ON SCHEMA notification_schema FROM PUBLIC;

-- ============================================================================
-- document_schema baseline tables (migrated from document_db)
-- ============================================================================
CREATE TABLE IF NOT EXISTS document_schema.documents (
    id                 uuid                        NOT NULL,
    content_type       character varying(150)      NOT NULL,
    file_size          bigint                      NOT NULL,
    original_file_name character varying(255)      NOT NULL,
    storage_key        character varying(500)      NOT NULL,
    stored_file_name   character varying(255)      NOT NULL,
    uploaded_at        timestamp(6) with time zone NOT NULL,
    CONSTRAINT documents_pkey PRIMARY KEY (id),
    CONSTRAINT uk_documents_storage_key UNIQUE (storage_key)
);

-- ============================================================================
-- rag_schema baseline tables (migrated from rag_db)
-- ============================================================================
CREATE TABLE IF NOT EXISTS rag_schema.document_chunks (
    id                 uuid                        NOT NULL,
    chunk_index        integer                     NOT NULL,
    content            text                        NOT NULL,
    created_at         timestamp(6) with time zone NOT NULL,
    document_id        uuid                        NOT NULL,
    original_file_name character varying(255)      NOT NULL,
    page_number        integer                     NOT NULL,
    CONSTRAINT document_chunks_pkey PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_document_chunks_document_id
    ON rag_schema.document_chunks USING btree (document_id);

CREATE TABLE IF NOT EXISTS rag_schema.vector_store (
    id        uuid                NOT NULL DEFAULT public.uuid_generate_v4(),
    content   text,
    metadata  json,
    embedding public.vector(768),
    CONSTRAINT vector_store_pkey PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS spring_ai_vector_index
    ON rag_schema.vector_store USING hnsw (embedding public.vector_cosine_ops);

CREATE TABLE IF NOT EXISTS rag_schema.chat_sessions (
    id         uuid                        NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    title      character varying(200)      NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    CONSTRAINT chat_sessions_pkey PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS rag_schema.chat_messages (
    id         uuid                        NOT NULL,
    content    text                        NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    feedback   integer,
    model      character varying(120),
    role       character varying(20)       NOT NULL,
    session_id uuid                        NOT NULL,
    CONSTRAINT chat_messages_pkey PRIMARY KEY (id),
    CONSTRAINT chat_messages_role_check CHECK (role::text = ANY (ARRAY['USER'::text, 'ASSISTANT'::text])),
    CONSTRAINT fk_chat_messages_session FOREIGN KEY (session_id) REFERENCES rag_schema.chat_sessions(id)
);

CREATE INDEX IF NOT EXISTS idx_chat_messages_session_created
    ON rag_schema.chat_messages USING btree (session_id, created_at);

CREATE TABLE IF NOT EXISTS rag_schema.chat_message_citations (
    message_id         uuid                   NOT NULL,
    chunk_index        integer,
    document_id        uuid,
    excerpt            text,
    original_file_name character varying(255),
    page_number        integer,
    score              double precision,
    citation_order     integer                NOT NULL,
    CONSTRAINT chat_message_citations_pkey PRIMARY KEY (message_id, citation_order),
    CONSTRAINT chat_message_citations_citation_order_check CHECK (citation_order >= 0),
    CONSTRAINT fk_citations_message FOREIGN KEY (message_id) REFERENCES rag_schema.chat_messages(id)
);
