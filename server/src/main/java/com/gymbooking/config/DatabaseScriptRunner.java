package com.gymbooking.config;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

/**
 * 受控数据库初始化执行器：
 * 仅在显式开启 app.db.run-init-scripts=true 时执行 database/schema 与 database/seed 脚本，
 * 复用 Spring Boot 本地 DataSource 配置，避免任何脚本或命令行暴露数据库密码。
 */
@Component
@ConditionalOnProperty(name = "app.db.run-init-scripts", havingValue = "true")
public class DatabaseScriptRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseScriptRunner.class);

    private final DataSource dataSource;

    public DatabaseScriptRunner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        Path baseDir = resolveDatabaseDir();
        Path schemaFile = baseDir.resolve("schema").resolve("001_init_schema.sql");
        Path seedFile = baseDir.resolve("seed").resolve("001_init_dict_and_demo.sql");

        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
        populator.setContinueOnError(false);
        populator.addScript(new FileSystemResource(schemaFile));
        populator.addScript(new FileSystemResource(seedFile));

        log.info("开始执行数据库建表与初始化脚本: {}, {}", schemaFile.getFileName(), seedFile.getFileName());
        populator.execute(dataSource);
        log.info("数据库建表与初始化脚本执行完成。");
    }

    private Path resolveDatabaseDir() {
        Path direct = Path.of("database").toAbsolutePath().normalize();
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path parent = Path.of("..", "database").toAbsolutePath().normalize();
        if (Files.isDirectory(parent)) {
            return parent;
        }
        throw new IllegalStateException("未找到 database 脚本目录");
    }
}
