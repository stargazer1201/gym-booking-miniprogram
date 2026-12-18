package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import com.gymbooking.security.AuthContext;
import com.gymbooking.security.AuthUser;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String BIND_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Set<String> VALID_ROLES = Set.of("MEMBER", "COACH", "ADMIN");

    private final JdbcTemplate jdbcTemplate;
    private final WechatAuthClient wechatAuthClient;
    private final StoreConfigService storeConfigService;
    private final AuditLogService auditLogService;
    private final Environment environment;
    private final int tokenTtlHours;

    public AuthService(
            JdbcTemplate jdbcTemplate,
            WechatAuthClient wechatAuthClient,
            StoreConfigService storeConfigService,
            AuditLogService auditLogService,
            Environment environment,
            @Value("${app.auth.token-ttl-hours:168}") int tokenTtlHours
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.wechatAuthClient = wechatAuthClient;
        this.storeConfigService = storeConfigService;
        this.auditLogService = auditLogService;
        this.environment = environment;
        this.tokenTtlHours = Math.max(1, tokenTtlHours);
    }

    @Transactional
    public Map<String, Object> wechatLogin(String jsCode, String nickname, String avatarUrl) {
        String openid = wechatAuthClient.exchangeCodeForOpenid(jsCode);
        return issueSessionForOpenid(openid, nickname, avatarUrl);
    }

    @Transactional
    public Map<String, Object> devMockLogin(String openid, String nickname) {
        if (!environment.acceptsProfiles(Profiles.of("dev"))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅开发环境支持本地模拟登录");
        }
        if (openid == null || openid.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "模拟登录身份标识不能为空");
        }
        return issueSessionForOpenid(openid.trim(), nickname, null);
    }

    @Transactional
    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            jdbcTemplate.update("UPDATE user_session SET revoked = 1 WHERE token = ?", token.trim());
        }
    }

    public AuthUser resolveSessionUser(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        LocalDateTime now = nowStoreTime();
        List<Map<String, Object>> sessions = jdbcTemplate.query(
                """
                SELECT u.id, u.nickname, u.status, s.expires_at, s.revoked
                FROM user_session s
                INNER JOIN sys_user u ON u.id = s.user_id
                WHERE s.token = ?
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("userId", rs.getLong("id"));
                    m.put("nickname", rs.getString("nickname"));
                    m.put("status", rs.getString("status"));
                    m.put("expiresAt", rs.getTimestamp("expires_at").toLocalDateTime());
                    m.put("revoked", rs.getBoolean("revoked"));
                    return m;
                },
                token.trim()
        );
        if (sessions.isEmpty()) {
            return null;
        }
        Map<String, Object> session = sessions.get(0);
        if (Boolean.TRUE.equals(session.get("revoked"))) {
            return null;
        }
        LocalDateTime expiresAt = (LocalDateTime) session.get("expiresAt");
        if (!expiresAt.isAfter(now)) {
            return null;
        }
        if (!"ENABLED".equals(session.get("status"))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "该账号已被停用，请联系管理员");
        }

        Long userId = (Long) session.get("userId");
        Set<String> roles = loadUserRoles(userId);
        Long memberProfileId = findProfileId("member_profile", userId);
        Long coachProfileId = findProfileId("coach_profile", userId);
        return new AuthUser(userId, (String) session.get("nickname"), roles, memberProfileId, coachProfileId);
    }

    public Map<String, Object> getCurrentUserInfo(Long userId) {
        List<Map<String, Object>> users = jdbcTemplate.query(
                "SELECT id, nickname, avatar_url, phone, status FROM sys_user WHERE id = ?",
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("userId", rs.getLong("id"));
                    m.put("nickname", rs.getString("nickname"));
                    m.put("avatarUrl", rs.getString("avatar_url"));
                    m.put("phone", rs.getString("phone"));
                    m.put("status", rs.getString("status"));
                    return m;
                },
                userId
        );
        if (users.isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户账号不存在");
        }
        Map<String, Object> user = users.get(0);
        Set<String> roles = loadUserRoles(userId);
        user.put("roles", roles);
        user.put("needBinding", roles.isEmpty());
        user.put("memberProfile", loadMemberProfileSummary(userId));
        user.put("coachProfile", loadCoachProfileSummary(userId));
        return user;
    }

    @Transactional
    public Map<String, Object> updateOwnProfile(Long userId, String nickname, String avatarUrl, String phone) {
        List<Map<String, Object>> existing = jdbcTemplate.queryForList(
                "SELECT nickname, avatar_url, phone FROM sys_user WHERE id = ?",
                userId
        );
        if (existing.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户账号不存在");
        }
        Map<String, Object> cur = existing.get(0);
        String finalNickname = (nickname != null && !nickname.isBlank()) ? nickname.trim() : (String) cur.get("nickname");
        String finalAvatar = avatarUrl != null ? avatarUrl.trim() : (String) cur.get("avatar_url");
        String finalPhone = phone != null ? phone.trim() : (String) cur.get("phone");

        jdbcTemplate.update(
                "UPDATE sys_user SET nickname = ?, avatar_url = ?, phone = ? WHERE id = ?",
                finalNickname, finalAvatar, finalPhone, userId
        );
        return getCurrentUserInfo(userId);
    }

    @Transactional
    public Map<String, Object> redeemBindingCode(Long userId, String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "绑定码不能为空");
        }
        String code = rawCode.trim().toUpperCase();
        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT id, code, target_role, target_profile_id, status, expires_at
                FROM binding_code
                WHERE code = ?
                FOR UPDATE
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("code", rs.getString("code"));
                    m.put("targetRole", rs.getString("target_role"));
                    m.put("targetProfileId", rs.getObject("target_profile_id") != null ? rs.getLong("target_profile_id") : null);
                    m.put("status", rs.getString("status"));
                    m.put("expiresAt", rs.getTimestamp("expires_at").toLocalDateTime());
                    return m;
                },
                code
        );
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "绑定码无效，请核对后重试");
        }

        Map<String, Object> binding = rows.get(0);
        if (!"UNUSED".equals(binding.get("status"))) {
            throw new BusinessException(ErrorCode.CONFLICT, "该绑定码已被使用或已作废");
        }
        LocalDateTime now = nowStoreTime();
        LocalDateTime expiresAt = (LocalDateTime) binding.get("expiresAt");
        if (!expiresAt.isAfter(now)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该绑定码已过期，请联系管理员重新生成");
        }

        String targetRole = (String) binding.get("targetRole");
        Long targetProfileId = (Long) binding.get("targetProfileId");
        if ("MEMBER".equals(targetRole)) {
            bindMemberProfile(userId, targetProfileId);
        } else if ("COACH".equals(targetRole)) {
            bindCoachProfile(userId, targetProfileId);
        } else if (!"ADMIN".equals(targetRole)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "绑定码角色配置异常");
        }

        jdbcTemplate.update(
                "INSERT IGNORE INTO sys_user_role (user_id, role_code) VALUES (?, ?)",
                userId, targetRole
        );
        jdbcTemplate.update(
                "UPDATE binding_code SET status = 'USED', used_by_user_id = ?, used_at = ? WHERE id = ?",
                userId, Timestamp.valueOf(now), binding.get("id")
        );

        Map<String, Object> auditDetail = new LinkedHashMap<>();
        auditDetail.put("targetRole", targetRole);
        auditDetail.put("targetProfileId", targetProfileId);
        auditDetail.put("boundUserId", userId);
        auditLogService.record(
                targetRole,
                "BIND_PROFILE",
                targetRole,
                targetProfileId != null ? String.valueOf(targetProfileId) : String.valueOf(userId),
                "使用一次性绑定码完成身份关联",
                auditDetail
        );

        return getCurrentUserInfo(userId);
    }

    @Transactional
    public Map<String, Object> generateBindingCode(String targetRole, Long targetProfileId, Integer expireHours) {
        String role = targetRole == null ? "" : targetRole.trim().toUpperCase();
        if (!VALID_ROLES.contains(role)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "目标角色仅支持 MEMBER / COACH / ADMIN");
        }
        if ("MEMBER".equals(role)) {
            ensureProfileExists("member_profile", targetProfileId, "会员档案不存在");
        } else if ("COACH".equals(role)) {
            ensureProfileExists("coach_profile", targetProfileId, "教练档案不存在");
        } else {
            targetProfileId = null;
        }

        int hours = (expireHours == null) ? 72 : Math.min(720, Math.max(1, expireHours));
        if (targetProfileId != null) {
            jdbcTemplate.update(
                    "UPDATE binding_code SET status = 'REVOKED' WHERE target_role = ? AND target_profile_id = ? AND status = 'UNUSED'",
                    role, targetProfileId
            );
        }

        String prefix = switch (role) {
            case "MEMBER" -> "M-";
            case "COACH" -> "C-";
            default -> "ADM-";
        };
        String code = prefix + randomCode(6);
        LocalDateTime expiresAt = nowStoreTime().plusHours(hours);
        AuthUser operator = AuthContext.getOrNull();
        Long operatorId = operator != null ? operator.userId() : null;

        KeyHolder keyHolder = new GeneratedKeyHolder();
        Long finalTargetProfileId = targetProfileId;
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO binding_code (code, target_role, target_profile_id, status, expires_at, created_by)
                    VALUES (?, ?, ?, 'UNUSED', ?, ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setString(1, code);
            ps.setString(2, role);
            if (finalTargetProfileId == null) {
                ps.setNull(3, java.sql.Types.BIGINT);
            } else {
                ps.setLong(3, finalTargetProfileId);
            }
            ps.setTimestamp(4, Timestamp.valueOf(expiresAt));
            if (operatorId == null) {
                ps.setNull(5, java.sql.Types.BIGINT);
            } else {
                ps.setLong(5, operatorId);
            }
            return ps;
        }, keyHolder);

        Long id = keyHolder.getKey().longValue();
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("targetRole", role);
        detail.put("targetProfileId", finalTargetProfileId);
        detail.put("expiresAt", expiresAt.toString());
        auditLogService.record(
                "ADMIN",
                "BIND_PROFILE",
                "BINDING_CODE",
                String.valueOf(id),
                "管理员签发一次性绑定码",
                detail
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("code", code);
        result.put("targetRole", role);
        result.put("targetProfileId", finalTargetProfileId);
        result.put("status", "UNUSED");
        result.put("expiresAt", expiresAt.toString());
        return result;
    }

    private Map<String, Object> issueSessionForOpenid(String openid, String nickname, String avatarUrl) {
        List<Map<String, Object>> users = jdbcTemplate.queryForList(
                "SELECT id, status FROM sys_user WHERE openid = ?",
                openid
        );
        Long userId;
        if (users.isEmpty()) {
            String initNickname = (nickname != null && !nickname.isBlank()) ? nickname.trim() : "微信用户";
            KeyHolder keyHolder = new GeneratedKeyHolder();
            jdbcTemplate.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO sys_user (openid, nickname, avatar_url, status) VALUES (?, ?, ?, 'ENABLED')",
                        Statement.RETURN_GENERATED_KEYS
                );
                ps.setString(1, openid);
                ps.setString(2, initNickname);
                ps.setString(3, avatarUrl);
                return ps;
            }, keyHolder);
            userId = keyHolder.getKey().longValue();
        } else {
            Map<String, Object> existing = users.get(0);
            if (!"ENABLED".equals(existing.get("status"))) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "该账号已被停用，请联系管理员");
            }
            userId = ((Number) existing.get("id")).longValue();
        }

        String token = generateSecureToken();
        LocalDateTime expiresAt = nowStoreTime().plusHours(tokenTtlHours);
        jdbcTemplate.update(
                "INSERT INTO user_session (token, user_id, expires_at, revoked) VALUES (?, ?, ?, 0)",
                token, userId, Timestamp.valueOf(expiresAt)
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", token);
        result.put("expiresAt", expiresAt.toString());
        result.put("user", getCurrentUserInfo(userId));
        return result;
    }

    private void bindMemberProfile(Long userId, Long memberProfileId) {
        if (memberProfileId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "会员绑定码缺少档案关联");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, user_id FROM member_profile WHERE id = ? FOR UPDATE",
                memberProfileId
        );
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "关联的会员档案不存在");
        }
        Number boundUser = (Number) rows.get(0).get("user_id");
        if (boundUser != null && boundUser.longValue() != userId) {
            throw new BusinessException(ErrorCode.CONFLICT, "该会员档案已绑定其他微信账号");
        }
        Long existingMemberForUser = findProfileId("member_profile", userId);
        if (existingMemberForUser != null && !existingMemberForUser.equals(memberProfileId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "当前账号已绑定其他会员档案");
        }
        jdbcTemplate.update("UPDATE member_profile SET user_id = ? WHERE id = ?", userId, memberProfileId);
    }

    private void bindCoachProfile(Long userId, Long coachProfileId) {
        if (coachProfileId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "教练绑定码缺少档案关联");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, user_id FROM coach_profile WHERE id = ? FOR UPDATE",
                coachProfileId
        );
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "关联的教练档案不存在");
        }
        Number boundUser = (Number) rows.get(0).get("user_id");
        if (boundUser != null && boundUser.longValue() != userId) {
            throw new BusinessException(ErrorCode.CONFLICT, "该教练档案已绑定其他微信账号");
        }
        Long existingCoachForUser = findProfileId("coach_profile", userId);
        if (existingCoachForUser != null && !existingCoachForUser.equals(coachProfileId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "当前账号已绑定其他教练档案");
        }
        jdbcTemplate.update("UPDATE coach_profile SET user_id = ? WHERE id = ?", userId, coachProfileId);
    }

    private void ensureProfileExists(String table, Long profileId, String notFoundMessage) {
        if (profileId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "档案ID不能为空");
        }
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE id = ?", Integer.class, profileId);
        if (count == null || count == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, notFoundMessage);
        }
    }

    private Set<String> loadUserRoles(Long userId) {
        List<String> list = jdbcTemplate.queryForList(
                "SELECT role_code FROM sys_user_role WHERE user_id = ? ORDER BY id ASC",
                String.class,
                userId
        );
        return new LinkedHashSet<>(list);
    }

    private Long findProfileId(String table, Long userId) {
        List<Long> ids = jdbcTemplate.queryForList(
                "SELECT id FROM " + table + " WHERE user_id = ? LIMIT 1",
                Long.class,
                userId
        );
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Map<String, Object> loadMemberProfileSummary(Long userId) {
        LocalDate today = LocalDate.now(storeConfigService.getStoreZone());
        List<Map<String, Object>> rows = jdbcTemplate.query(
                "SELECT id, member_no, name, gender, phone, status, valid_until FROM member_profile WHERE user_id = ? LIMIT 1",
                (rs, rowNum) -> {
                    String managedStatus = rs.getString("status");
                    LocalDate validUntil = rs.getDate("valid_until").toLocalDate();
                    String effectiveStatus = ("ACTIVE".equals(managedStatus) && validUntil.isBefore(today))
                            ? "EXPIRED"
                            : managedStatus;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("memberNo", rs.getString("member_no"));
                    m.put("name", rs.getString("name"));
                    m.put("gender", rs.getString("gender"));
                    m.put("phone", rs.getString("phone"));
                    m.put("managedStatus", managedStatus);
                    m.put("effectiveStatus", effectiveStatus);
                    m.put("validUntil", validUntil.toString());
                    return m;
                },
                userId
        );
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<String, Object> loadCoachProfileSummary(Long userId) {
        List<Map<String, Object>> rows = jdbcTemplate.query(
                "SELECT id, coach_no, name, specialty, bio, avatar_url, status FROM coach_profile WHERE user_id = ? LIMIT 1",
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("coachNo", rs.getString("coach_no"));
                    m.put("name", rs.getString("name"));
                    m.put("specialty", rs.getString("specialty"));
                    m.put("bio", rs.getString("bio"));
                    m.put("avatarUrl", rs.getString("avatar_url"));
                    m.put("status", rs.getString("status"));
                    return m;
                },
                userId
        );
        return rows.isEmpty() ? null : rows.get(0);
    }

    private LocalDateTime nowStoreTime() {
        ZoneId zone = storeConfigService.getStoreZone();
        return LocalDateTime.now(zone);
    }

    private String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String randomCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(BIND_ALPHABET.charAt(SECURE_RANDOM.nextInt(BIND_ALPHABET.length())));
        }
        return sb.toString();
    }
}
