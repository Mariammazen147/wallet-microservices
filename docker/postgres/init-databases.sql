-- One PostgreSQL server, one database per service (database-per-service pattern).
-- No service can read another service's tables; they talk over HTTP or Kafka instead.
CREATE DATABASE user_db;
CREATE DATABASE wallet_db;
CREATE DATABASE transfer_db;
CREATE DATABASE notification_db;
