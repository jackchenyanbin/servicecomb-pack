/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

CREATE TABLE IF NOT EXISTS TxEvent (
  surrogateId BIGSERIAL PRIMARY KEY,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  creationTime timestamp(6) NOT NULL DEFAULT CURRENT_DATE,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  type varchar(50) NOT NULL,
  compensationMethod varchar(512) NOT NULL,
  expiryTime timestamp(6) NOT NULL,
  retryMethod varchar(512) NOT NULL,
  retries int NOT NULL DEFAULT 0,
  payloads bytea
);

-- saga_events_index (surrogateId-leading, duplicated the primary key) and
-- saga_global_tx_index (left prefix of saga_events_tx_local_type_index) were
-- removed as redundant; existing deployments should DROP them manually.
CREATE INDEX IF NOT EXISTS saga_events_archive_index ON TxEvent (type, creationTime);
-- hot-path indexes: scanner type/cursor seeks, index-only subquery probes,
-- timeout scan by expiry, and the serviceName REST lookup
CREATE INDEX IF NOT EXISTS saga_events_type_id_index ON TxEvent (type, surrogateId);
CREATE INDEX IF NOT EXISTS saga_events_tx_local_type_index ON TxEvent (globalTxId, localTxId, type);
CREATE INDEX IF NOT EXISTS saga_events_type_expiry_index ON TxEvent (type, expiryTime);
CREATE INDEX IF NOT EXISTS saga_events_service_index ON TxEvent (serviceName);


CREATE TABLE IF NOT EXISTS Command (
  surrogateId BIGSERIAL PRIMARY KEY,
  eventId bigint NOT NULL UNIQUE,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  compensationMethod varchar(512) NOT NULL,
  payloads bytea,
  status varchar(12),
  lastModified timestamp(6) NOT NULL DEFAULT CURRENT_DATE,
  version bigint NOT NULL
);

CREATE INDEX IF NOT EXISTS saga_commands_index ON Command (surrogateId, eventId, globalTxId, localTxId, status);
-- markCommandAsDone seeks by transaction; the compensate picker seeks by status
CREATE INDEX IF NOT EXISTS saga_commands_tx_local_status_index ON Command (globalTxId, localTxId, status);
CREATE INDEX IF NOT EXISTS saga_commands_status_tx_index ON Command (status, globalTxId, eventId);


CREATE TABLE IF NOT EXISTS TxTimeout (
  surrogateId BIGSERIAL PRIMARY KEY,
  eventId bigint NOT NULL UNIQUE,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  type varchar(50) NOT NULL,
  expiryTime TIMESTAMP NOT NULL,
  status varchar(12),
  version bigint NOT NULL
);

CREATE INDEX IF NOT EXISTS saga_timeouts_index ON TxTimeout (surrogateId, expiryTime, globalTxId, localTxId, status);
CREATE INDEX IF NOT EXISTS saga_timeouts_expiry_index ON TxTimeout (status, expiryTime);
-- partial index: the periodic mark-done update only touches non-DONE rows
CREATE INDEX IF NOT EXISTS saga_timeouts_active_index ON TxTimeout (globalTxId, localTxId) WHERE status <> 'DONE';


CREATE TABLE IF NOT EXISTS TxEvent_backup (
  surrogateId BIGINT PRIMARY KEY,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  creationTime timestamp(6) NOT NULL,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  type varchar(50) NOT NULL,
  compensationMethod varchar(512) NOT NULL,
  expiryTime timestamp(6) NOT NULL,
  retryMethod varchar(512) NOT NULL,
  retries int NOT NULL DEFAULT 0,
  payloads bytea
);

CREATE INDEX IF NOT EXISTS saga_events_backup_index ON TxEvent_backup (globalTxId);


CREATE TABLE IF NOT EXISTS Command_backup (
  surrogateId BIGINT PRIMARY KEY,
  eventId bigint NOT NULL,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  compensationMethod varchar(512) NOT NULL,
  payloads bytea,
  status varchar(12),
  lastModified timestamp(6) NOT NULL,
  version bigint NOT NULL
);

CREATE INDEX IF NOT EXISTS saga_commands_backup_index ON Command_backup (globalTxId);


CREATE TABLE IF NOT EXISTS TxTimeout_backup (
  surrogateId BIGINT PRIMARY KEY,
  eventId bigint NOT NULL,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  type varchar(50) NOT NULL,
  expiryTime TIMESTAMP NOT NULL,
  status varchar(12),
  version bigint NOT NULL
);

CREATE INDEX IF NOT EXISTS saga_timeouts_backup_index ON TxTimeout_backup (globalTxId);

CREATE TABLE IF NOT EXISTS tcc_global_tx_event (
  surrogateId BIGSERIAL PRIMARY KEY,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  txType varchar(12),
  status varchar(12),
  creationTime timestamp(6) NOT NULL DEFAULT CURRENT_DATE,
  lastModified timestamp(6) NOT NULL DEFAULT CURRENT_DATE
);

CREATE UNIQUE INDEX IF NOT EXISTS tcc_global_tx_event_index ON tcc_global_tx_event (globalTxId, localTxId, parentTxId, txType);

CREATE TABLE IF NOT EXISTS tcc_participate_event (
  surrogateId BIGSERIAL PRIMARY KEY,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  confirmMethod varchar(512) NOT NULL,
  cancelMethod varchar(512) NOT NULL,
  status varchar(50) NOT NULL,
  creationTime timestamp(6) NOT NULL DEFAULT CURRENT_DATE,
  lastModified timestamp(6) NOT NULL DEFAULT CURRENT_DATE
);

CREATE UNIQUE INDEX IF NOT EXISTS tcc_participate_event_index ON tcc_participate_event (globalTxId, localTxId, parentTxId);

CREATE TABLE IF NOT EXISTS tcc_tx_event (
  surrogateId BIGSERIAL PRIMARY KEY,
  globalTxId varchar(36) NOT NULL,
  localTxId varchar(36) NOT NULL,
  parentTxId varchar(36) DEFAULT NULL,
  serviceName varchar(36) NOT NULL,
  instanceId varchar(36) NOT NULL,
  methodInfo varchar(512) NOT NULL,
  txType varchar(12),
  status varchar(12),
  creationTime timestamp(6) NOT NULL DEFAULT CURRENT_DATE,
  lastModified timestamp(6) NOT NULL DEFAULT CURRENT_DATE
);

CREATE UNIQUE INDEX IF NOT EXISTS tcc_tx_event_index ON tcc_tx_event (globalTxId, localTxId, parentTxId, txType);

CREATE TABLE IF NOT EXISTS master_lock (
  serviceName varchar(36) not NULL,
  expireTime timestamp(3) not NULL,
  lockedTime timestamp(3) not NULL,
  instanceId  varchar(255) not NULL,
  PRIMARY KEY (serviceName)
);

CREATE INDEX IF NOT EXISTS master_lock_index ON master_lock (serviceName);
