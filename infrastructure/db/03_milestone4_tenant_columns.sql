-- Milestone 4: Multi-Tenant & Role-Based Access Columns in document_schema and rag_schema
-- Idempotent migration script for existing devdesk_db instances.
-- Keeps service schema ownership intact (no cross-schema foreign keys into auth_schema).

DO $$
DECLARE
    default_tenant_id uuid;
    default_user_id uuid;
BEGIN
    SELECT id INTO default_tenant_id
    FROM auth_schema.tenants
    WHERE slug = 'devdesk-demo'
    ORDER BY created_at ASC
    LIMIT 1;

    IF default_tenant_id IS NULL THEN
        SELECT id INTO default_tenant_id
        FROM auth_schema.tenants
        WHERE is_system_platform = false
        ORDER BY created_at ASC
        LIMIT 1;
    END IF;

    IF default_tenant_id IS NULL THEN
        default_tenant_id := '00000000-0000-0000-0000-000000000001'::uuid;
    END IF;

    SELECT id INTO default_user_id
    FROM auth_schema.users
    WHERE tenant_id = default_tenant_id
    ORDER BY created_at ASC
    LIMIT 1;

    IF default_user_id IS NULL THEN
        default_user_id := '00000000-0000-0000-0000-000000000001'::uuid;
    END IF;

    -- 1. document_schema.documents
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'document_schema' AND table_name = 'documents' AND column_name = 'tenant_id'
    ) THEN
        ALTER TABLE document_schema.documents ADD COLUMN tenant_id uuid;
        UPDATE document_schema.documents SET tenant_id = default_tenant_id WHERE tenant_id IS NULL;
        ALTER TABLE document_schema.documents ALTER COLUMN tenant_id SET NOT NULL;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'document_schema' AND table_name = 'documents' AND column_name = 'uploaded_by'
    ) THEN
        ALTER TABLE document_schema.documents ADD COLUMN uploaded_by uuid;
        UPDATE document_schema.documents SET uploaded_by = default_user_id WHERE uploaded_by IS NULL;
        ALTER TABLE document_schema.documents ALTER COLUMN uploaded_by SET NOT NULL;
    END IF;

    -- 2. document_schema.document_allowed_roles
    CREATE TABLE IF NOT EXISTS document_schema.document_allowed_roles (
        document_id uuid                  NOT NULL,
        role_name   character varying(80) NOT NULL,
        CONSTRAINT pk_document_allowed_roles PRIMARY KEY (document_id, role_name),
        CONSTRAINT fk_document_allowed_roles_doc FOREIGN KEY (document_id)
            REFERENCES document_schema.documents(id) ON DELETE CASCADE
    );

    INSERT INTO document_schema.document_allowed_roles (document_id, role_name)
    SELECT d.id, r.role_name
    FROM document_schema.documents d
    CROSS JOIN (VALUES ('ADMIN'), ('EMPLOYEE'), ('SUPPORT_AGENT')) AS r(role_name)
    WHERE NOT EXISTS (
        SELECT 1 FROM document_schema.document_allowed_roles existing
        WHERE existing.document_id = d.id
    );

    CREATE INDEX IF NOT EXISTS idx_documents_tenant_uploaded_at
        ON document_schema.documents USING btree (tenant_id, uploaded_at);

    -- 3. rag_schema.document_chunks
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'rag_schema' AND table_name = 'document_chunks' AND column_name = 'tenant_id'
    ) THEN
        ALTER TABLE rag_schema.document_chunks ADD COLUMN tenant_id uuid;
        UPDATE rag_schema.document_chunks SET tenant_id = default_tenant_id WHERE tenant_id IS NULL;
        ALTER TABLE rag_schema.document_chunks ALTER COLUMN tenant_id SET NOT NULL;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'rag_schema' AND table_name = 'document_chunks' AND column_name = 'allowed_roles'
    ) THEN
        ALTER TABLE rag_schema.document_chunks ADD COLUMN allowed_roles character varying(500);
        UPDATE rag_schema.document_chunks
        SET allowed_roles = 'ADMIN,EMPLOYEE,SUPPORT_AGENT'
        WHERE allowed_roles IS NULL;
        ALTER TABLE rag_schema.document_chunks ALTER COLUMN allowed_roles SET NOT NULL;
    END IF;

    CREATE INDEX IF NOT EXISTS idx_document_chunks_tenant_doc
        ON rag_schema.document_chunks USING btree (tenant_id, document_id);

    -- 4. rag_schema.chat_sessions
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'rag_schema' AND table_name = 'chat_sessions' AND column_name = 'tenant_id'
    ) THEN
        ALTER TABLE rag_schema.chat_sessions ADD COLUMN tenant_id uuid;
        UPDATE rag_schema.chat_sessions SET tenant_id = default_tenant_id WHERE tenant_id IS NULL;
        ALTER TABLE rag_schema.chat_sessions ALTER COLUMN tenant_id SET NOT NULL;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'rag_schema' AND table_name = 'chat_sessions' AND column_name = 'user_id'
    ) THEN
        ALTER TABLE rag_schema.chat_sessions ADD COLUMN user_id uuid;
        UPDATE rag_schema.chat_sessions SET user_id = default_user_id WHERE user_id IS NULL;
        ALTER TABLE rag_schema.chat_sessions ALTER COLUMN user_id SET NOT NULL;
    END IF;

    CREATE INDEX IF NOT EXISTS idx_chat_sessions_tenant_user_updated
        ON rag_schema.chat_sessions USING btree (tenant_id, user_id, updated_at);
END $$;
