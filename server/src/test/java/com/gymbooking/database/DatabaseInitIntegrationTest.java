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

        // 校验全库核心一致性：不存在 booked_count 与实际 ACTIVE 预约数不符的场次，不存在超卖
        Integer oversellCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking_session WHERE booked_count > capacity OR booked_count < 0",
                Integer.class
        );
        Integer mismatchBookedCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM booking_session bs
                WHERE bs.booked_count <> (
                    SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE'
                )
                """,
                Integer.class
        );
        assertThat(oversellCount).isZero();
        assertThat(mismatchBookedCount).isZero();

        List<String> coreTables = List.of(
                "sys_dict_type", "sys_dict_item", "store_config",
                "sys_user", "sys_user_role", "member_profile", "coach_profile",
                "venue", "coach_available_slot", "venue_open_slot", "course_template",
                "booking_session", "resource_occupancy", "reservation",
                "idempotency_record", "teaching_record", "audit_log"
        );
        StringBuilder snapshot = new StringBuilder("DB_VERIFY_SNAPSHOT:");
        for (String table : coreTables) {
            Integer cnt = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
            snapshot.append(" ").append(table).append("=").append(cnt);
        }
        System.out.println(snapshot);
    }
}
