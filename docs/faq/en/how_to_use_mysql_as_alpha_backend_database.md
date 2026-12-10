**Problem:** How to use MySQL as alpha's backend database?

**Solution:** To replace the default database from postgreSQL to MySQL:
1. run MySQL
   ```bash
   docker run -d -e "MYSQL_ROOT_PASSWORD=password" -e "MYSQL_DATABASE=saga" -e "MYSQL_USER=saga" -e "MYSQL_PASSWORD=password" -p 3306:3306 mysql/mysql-server:5.7
   ```

2. Make sure the MySQL JDBC driver is available to Alpha, in either of the following ways:

    * Build from source with the `mysql` maven profile (`mvn clean install -DskipTests -Pmysql`), then the driver
      (`com.mysql:mysql-connector-j`) is bundled into the executable jar and no extra setup is needed.
    * Or create a `plugins` directory and put `mysql-connector-j-8.x.jar` (available
      on [Maven Central](https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/)) into it, then add all JAR files
      in this directory to the classpath with the `-Dloader.path` system property.

3. Run alpha. Please make sure MySQL is up before this step. You can run alpha through docker or executable file.

   **Note**: In the default `saga-db` specification Alpha reads its datasource from the
   `alpha.spec.saga.db.datasource.*` properties, so configure them instead of `spring.datasource.*`. The `mysql` spring
   profile only sets `spring.datasource.*`, which is overridden and does not take effect in saga-db mode.

    * via docker

      When using the release kit, create a `plugins` directory on the machine for mounting the container internal
      directory `/maven/saga/plugins`, and copy `mysql-connector-j-8.x.jar` into it. If the driver is already bundled
      via `-Pmysql`, omit the volume mount and `-Dloader.path`.

      ```bash
      docker run -d -p 8080:8080 -p 8090:8090 -v ./plugins:/maven/saga/plugins -e "JAVA_OPTS=-Dloader.path=/maven/saga/plugins -Dalpha.spec.saga.db.datasource.url=jdbc:mysql://${host_address}:3306/saga?useSSL=false -Dalpha.spec.saga.db.datasource.username=saga -Dalpha.spec.saga.db.datasource.password=password -Dalpha.spec.saga.db.datasource.driver-class-name=com.mysql.cj.jdbc.Driver -Dalpha.spec.saga.db.datasource.platform=mysql" alpha-server:${saga_version}
      ```

   * via executable file

     When using the release kit, create a `plugins` directory in the same directory as alpha-server-$
     {saga_version}-exec.jar and copy `mysql-connector-j-8.x.jar` into it. If the driver is already bundled via
     `-Pmysql`, omit `-Dloader.path`.

      ```bash
      java -Dloader.path=./plugins -D"alpha.spec.saga.db.datasource.url=jdbc:mysql://${host_address}:3306/saga?useSSL=false" -Dalpha.spec.saga.db.datasource.username=saga -Dalpha.spec.saga.db.datasource.password=password -Dalpha.spec.saga.db.datasource.driver-class-name=com.mysql.cj.jdbc.Driver -Dalpha.spec.saga.db.datasource.platform=mysql -jar alpha-server-${saga_version}-exec.jar
      ```

   **Notice**: Please change `${saga_version}` and `${host_address}` to the actual value before you execute the command.


   **Note**: By default, port 8080 is used to serve omega's request via gRPC while port 8090 is used to query the events stored in alpha.


   **Note**: Please configuration serverTimezone property in MySQL connection string