**问题描述:** 如何使用MySQL作为alpha的后台数据库？

**解决方法:** 使用MySQL来替换默认的数据库PostgreSQL：
1. 运行MySQL
   ```bash
   docker run -d -e "MYSQL_ROOT_PASSWORD=password" -e "MYSQL_DATABASE=saga" -e "MYSQL_USER=saga" -e "MYSQL_PASSWORD=password" -p 3306:3306 mysql/mysql-server:5.7
   ```

2. 确保 Alpha 可以使用 MySQL JDBC 驱动，以下两种方式任选其一：

    * 从源码构建时加上 `mysql` maven profile（`mvn clean install -DskipTests -Pmysql`），驱动（`com.mysql:mysql-connector-j`
      ）会自动打包进可执行 jar，无需额外配置。
    * 或者创建 `plugins` 目录，将 `mysql-connector-j-8.x.jar`
      （可从 [Maven Central](https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/) 获取）复制到该目录，再使用
      `-Dloader.path` 参数将该目录下所有 JAR 添加到 classpath。

3. 运行alpha。请确保MySQL在此前已成功启动。alpha的运行可通过docker或可执行文件的方式。

   **注意**: 在默认的 `saga-db` 规格下，Alpha 从 `alpha.spec.saga.db.datasource.*` 相关属性读取数据源配置，请配置这些属性而不是
   `spring.datasource.*`。`mysql` 这个 spring profile 只设置了 `spring.datasource.*`，在 saga-db 模式下会被覆盖而不生效。

    * 通过docker

      使用官方发行包时，在本机创建 `plugins` 目录，用来挂载镜像内部目录 `/maven/saga/plugins`，复制
      `mysql-connector-j-8.x.jar` 到 `plugins` 目录。如果驱动已通过 `-Pmysql` 内置，可省略目录挂载和 `-Dloader.path` 参数。

      ```bash
      docker run -d -p 8080:8080 -p 8090:8090 -v ./plugins:/maven/saga/plugins -e "JAVA_OPTS=-Dloader.path=/maven/saga/plugins -Dalpha.spec.saga.db.datasource.url=jdbc:mysql://${host_address}:3306/saga?serverTimezone=GMT%2b8&useSSL=false -Dalpha.spec.saga.db.datasource.username=saga -Dalpha.spec.saga.db.datasource.password=password -Dalpha.spec.saga.db.datasource.driver-class-name=com.mysql.cj.jdbc.Driver -Dalpha.spec.saga.db.datasource.platform=mysql" alpha-server:${saga_version}
      ```

   * 通过可执行文件

     使用官方发行包时，在 alpha-server-${saga_version}-exec.jar 同级目录下创建 `plugins` 目录，复制
     `mysql-connector-j-8.x.jar` 到 `plugins` 目录中。如果驱动已通过 `-Pmysql` 内置，可省略 `-Dloader.path` 参数。

      ```bash
      java -Dloader.path=./plugins -D"alpha.spec.saga.db.datasource.url=jdbc:mysql://${host_address}:3306/saga?serverTimezone=GMT%2b8&useSSL=false" -Dalpha.spec.saga.db.datasource.username=saga -Dalpha.spec.saga.db.datasource.password=password -Dalpha.spec.saga.db.datasource.driver-class-name=com.mysql.cj.jdbc.Driver -Dalpha.spec.saga.db.datasource.platform=mysql -jar alpha-server-${saga_version}-exec.jar
      ```
      **注意**: 请在运行命令前将`${saga_version}`和`${host_address}`更改为实际值。

   **注意**: 默认情况下，8080端口用于处理omega处发起的gRPC的请求，而8090端口用于处理查询存储在alpha处的事件信息。

   **注意**: 请确保MySQL连接串中设置了正确的时区参数`serverTimezone=GMT%2b8`。