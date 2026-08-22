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

package org.apache.servicecomb.pack.alpha.spec.saga.db.properties;

import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "alpha.spec.saga.db")
public class SpecSagaDbProperties {
  private DataSourceProperties datasource;

  private ArchiveProperties archive = new ArchiveProperties();

  public DataSourceProperties getDatasource() {
    return datasource;
  }

  public void setDatasource(DataSourceProperties datasource) {
    this.datasource = datasource;
  }

  public ArchiveProperties getArchive() {
    return archive;
  }

  public void setArchive(ArchiveProperties archive) {
    this.archive = archive;
  }

  /**
   * Archive policy for the finished saga transactions.
   *
   * alpha.spec.saga.db.archive.enabled enable or disable the archive task, default false
   * alpha.spec.saga.db.archive.mode delete the finished events or migrate them into backup tables, default delete
   * alpha.spec.saga.db.archive.retention-days only handle the global transactions ended before the retention period, default 30
   * alpha.spec.saga.db.archive.batch-size the max number of global transactions handled per run, default 500
   * alpha.spec.saga.db.archive.interval-seconds the interval between two archive runs, default 3600
   */
  public static class ArchiveProperties {
    private boolean enabled = false;

    private ArchiveMode mode = ArchiveMode.DELETE;

    private int retentionDays = 30;

    private int batchSize = 500;

    private long intervalSeconds = 3600;

    public boolean isEnabled() {
      return enabled;
    }

    public void setEnabled(boolean enabled) {
      this.enabled = enabled;
    }

    public ArchiveMode getMode() {
      return mode;
    }

    public void setMode(ArchiveMode mode) {
      this.mode = mode;
    }

    public int getRetentionDays() {
      return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
      this.retentionDays = retentionDays;
    }

    public int getBatchSize() {
      return batchSize;
    }

    public void setBatchSize(int batchSize) {
      this.batchSize = batchSize;
    }

    public long getIntervalSeconds() {
      return intervalSeconds;
    }

    public void setIntervalSeconds(long intervalSeconds) {
      this.intervalSeconds = intervalSeconds;
    }
  }

  public enum ArchiveMode {
    /**
     * Delete the finished events directly.
     */
    DELETE,
    /**
     * Move the finished events into the backup tables before deleting them.
     */
    MIGRATE
  }
}