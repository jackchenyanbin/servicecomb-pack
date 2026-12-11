## ---------------------------------------------------------------------------
## Licensed to the Apache Software Foundation (ASF) under one or more
## contributor license agreements.  See the NOTICE file distributed with
## this work for additional information regarding copyright ownership.
## The ASF licenses this file to You under the Apache License, Version 2.0
## (the "License"); you may not use this file except in compliance with
## the License.  You may obtain a copy of the License at
##
##      http://www.apache.org/licenses/LICENSE-2.0
##
## Unless required by applicable law or agreed to in writing, software
## distributed under the License is distributed on an "AS IS" BASIS,
## WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
## See the License for the specific language governing permissions and
## limitations under the License.
## ---------------------------------------------------------------------------

# Build the executable jar first, then build the image from the repository root:
#   mvnw -pl alpha/alpha-server -am package -DskipTests
#   docker build -f deploy/docker/Dockerfile -t alpha-server:0.8.1 .
FROM eclipse-temurin:17-jre

# curl is used by the container health check
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

ARG JAR_FILE=alpha/alpha-server/target/saga/alpha-server-0.8.1-exec.jar
COPY ${JAR_FILE} /app/alpha-server.jar

# 8080: gRPC (alpha.server.port), 8090: HTTP/actuator (server.port)
EXPOSE 8080 8090

# JAVA_OPTS can be used to pass extra JVM/Spring options, e.g. -Dspring.profiles.active=prd
ENTRYPOINT exec java $JAVA_OPTS --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.util=ALL-UNNAMED -jar /app/alpha-server.jar