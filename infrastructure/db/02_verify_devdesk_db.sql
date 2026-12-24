-- Verify extensions, schemas, and migrated row counts in devdesk_db
SELECT extname, extversion FROM pg_extension ORDER BY extname;

SELECT schema_name
FROM information_schema.schemata
WHERE schema_name IN (
    'auth_schema',
    'document_schema',
    'rag_schema',
    'ticket_schema',
    'analytics_schema',
    'notification_schema'
)
ORDER BY schema_name;

SELECT 'document_schema.documents' AS table_name, COUNT(*) AS row_count FROM document_schema.documents
UNION ALL
SELECT 'rag_schema.document_chunks', COUNT(*) FROM rag_schema.document_chunks
UNION ALL
SELECT 'rag_schema.vector_store', COUNT(*) FROM rag_schema.vector_store
UNION ALL
SELECT 'rag_schema.chat_sessions', COUNT(*) FROM rag_schema.chat_sessions
UNION ALL
SELECT 'rag_schema.chat_messages', COUNT(*) FROM rag_schema.chat_messages
UNION ALL
SELECT 'rag_schema.chat_message_citations', COUNT(*) FROM rag_schema.chat_message_citations
ORDER BY table_name;
