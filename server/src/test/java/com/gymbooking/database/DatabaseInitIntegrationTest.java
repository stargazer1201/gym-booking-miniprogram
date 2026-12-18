package com.gymbooking.database;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

@SpringBootTest
class DatabaseInitIntegrationTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void schemaAndSeedScriptsShouldInitializeIdempotentlyInMysql() {
        Path dbDir = Path.of("..", "database").toAbsolutePath().normalize();
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
        populator.setContinueOnError(false);
        populator.addScript(new FileSystemResource(dbDir.resolve("schema").resolve("001_init_schema.sql")));
        populator.addScript(new FileSystemResource(dbDir.resolve("seed").resolve("001_init_dict_and_demo.sql")));

        // 连续执行两次以验证建表与初始化数据脚本的幂等性
        populator.execute(dataSource);
        populator.execute(dataSource);

        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()",
                String.class
        );
        assertThat(tables).contains(
                "sys_dict_type", "sys_dict_item", "store_config",
                "sys_user", "sys_user_role", "user_session",
                "member_profile", "coach_profile", "binding_code",
                "venue", "coach_available_slot", "venue_open_slot",
                "course_template", "booking_session", "resource_occupancy",
                "reservation", "idempotency_record", "teaching_record", "audit_log"
        );

        Integer dictTypeCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_dict_type", Integer.class);
        Integer dictItemCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_dict_item", Integer.class);
        Integer configCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM store_config", Integer.class);
        Integer memberCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM member_profile", Integer.class);
        Integer venueCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM venue", Integer.class);

        assertThat(dictTypeCount).isGreaterThanOrEqualTo(12);
        assertThat(dictItemCount).isGreaterThanOrEqualTo(35);
        assertThat(configCount).isGreaterThanOrEqualTo(7);
        assertThat(memberCount).isGreaterThanOrEqualTo(6);
        assertThat(venueCount).isGreaterThanOrEqualTo(3);
    }
}
