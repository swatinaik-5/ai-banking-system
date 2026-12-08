-- Local development databases. Each microservice owns its own database.
-- This script runs only when the PostgreSQL data volume is initialized.
CREATE DATABASE account_db;
CREATE DATABASE transaction_db;
CREATE DATABASE ai_advisor_db;
