-- ============================================================================
-- 健身房会员预约管理微信小程序 - 初始数据字典、门店规则与虚构演示数据脚本
-- 特点：可重复执行（幂等），仅包含虚构演示人员与联系方式，不包含真实密钥或隐私。
-- ============================================================================

-- 1. 数据字典类型
INSERT INTO sys_dict_type (dict_code, dict_name, category, is_system, status, remark) VALUES
('venue_type', '场地类型', 'BUSINESS_CATEGORY', 1, 'ENABLED', '可独立预约空间类型，管理员可自由扩展'),
('course_category', '团课分类', 'BUSINESS_CATEGORY', 1, 'ENABLED', '团体课程分类标签，管理员可自由扩展'),
('cancel_reason_type', '取消原因分类', 'BUSINESS_CATEGORY', 1, 'ENABLED', '会员或管理员取消预约常用原因'),
('role_type', '角色类型', 'SYSTEM_STATUS', 1, 'ENABLED', '系统授权角色'),
('member_status', '会员资格状态', 'SYSTEM_STATUS', 1, 'ENABLED', '有效/冻结/停用由管理员维护；已过期按有效期自动判定'),
('resource_status', '资源启停状态', 'SYSTEM_STATUS', 1, 'ENABLED', '场地、教练、排班、课程模板启用状态'),
('reservation_type', '预约类型', 'SYSTEM_STATUS', 1, 'ENABLED', '场地预约 / 教练一对一 / 团体课程'),
('session_status', '场次状态', 'SYSTEM_STATUS', 1, 'ENABLED', '预约场次生命周期状态'),
('reservation_status', '预约状态', 'SYSTEM_STATUS', 1, 'ENABLED', '会员预约单状态'),
('attendance_status', '到课状态', 'SYSTEM_STATUS', 1, 'ENABLED', '授课类预约到课结果，与预约状态独立'),
('teaching_status', '授课完成状态', 'SYSTEM_STATUS', 1, 'ENABLED', '一对一与团课的授课完成状态'),
('audit_action', '审计操作类型', 'SYSTEM_STATUS', 1, 'ENABLED', '关键管理与更正操作留痕分类')
ON DUPLICATE KEY UPDATE
    dict_name = VALUES(dict_name),
    category = VALUES(category),
    remark = VALUES(remark);

-- 2. 数据字典项（业务分类 is_system=0 可自由增删改；系统状态 is_system=1 锁定编码防误删）
INSERT INTO sys_dict_item (dict_code, item_code, item_label, tag_style, sort_order, is_system, status, remark) VALUES
-- 场地类型（初始示例，管理员可灵活扩展）
('venue_type', 'PRIVATE_ROOM', '独立训练室', 'primary', 1, 0, 'ENABLED', '私密单人/自主力量与功能训练室'),
('venue_type', 'MULTI_ROOM', '多功能室', 'success', 2, 0, 'ENABLED', '拉伸、普拉提与综合训练多功能房间'),
('venue_type', 'STUDIO', '操房', 'warning', 3, 0, 'ENABLED', '团体课程与有氧训练空间'),

-- 团课分类
('course_category', 'CARDIO', '燃脂有氧', 'danger', 1, 0, 'ENABLED', '搏击操、尊巴、HIIT 等高心率有氧'),
('course_category', 'STRENGTH', '力量塑形', 'primary', 2, 0, 'ENABLED', '杠铃操、核心塑形、普拉提等'),
('course_category', 'YOGA', '瑜伽拉伸', 'success', 3, 0, 'ENABLED', '舒缓瑜伽、体态放松与筋膜拉伸'),

-- 取消原因分类
('cancel_reason_type', 'SCHEDULE_CHANGE', '临时行程变更', 'default', 1, 0, 'ENABLED', '会员个人时间变动'),
('cancel_reason_type', 'HEALTH_ISSUE', '身体不适', 'warning', 2, 0, 'ENABLED', '临时身体原因不便训练'),
('cancel_reason_type', 'REBOOK_OTHER', '改约其他时段', 'primary', 3, 0, 'ENABLED', '调整为其他课程或时段'),
('cancel_reason_type', 'COACH_UNAVAILABLE', '教练临时变动', 'danger', 4, 0, 'ENABLED', '管理员整场或代取消原因'),
('cancel_reason_type', 'VENUE_MAINTENANCE', '场地维护调整', 'warning', 5, 0, 'ENABLED', '场地临时维护或设备检修'),

-- 角色类型
('role_type', 'MEMBER', '会员', 'primary', 1, 1, 'ENABLED', '查询与预约场地/一对一/团课'),
('role_type', 'COACH', '教练', 'success', 2, 1, 'ENABLED', '查看本人课表与学员，登记到课与授课完成'),
('role_type', 'ADMIN', '管理员', 'warning', 3, 1, 'ENABLED', '维护档案、资源、排班、团课、字典与全店预约'),

-- 会员资格状态
('member_status', 'ACTIVE', '有效', 'success', 1, 1, 'ENABLED', '管理状态有效且未超过有效期截止日'),
('member_status', 'FROZEN', '冻结', 'warning', 2, 1, 'ENABLED', '管理员手动冻结，暂停新预约'),
('member_status', 'DISABLED', '停用', 'danger', 3, 1, 'ENABLED', '管理员手动停用，禁止新预约'),
('member_status', 'EXPIRED', '已过期', 'default', 4, 1, 'ENABLED', '系统按门店时区比对 valid_until 自动判定'),

-- 资源启停状态
('resource_status', 'ENABLED', '启用中', 'success', 1, 1, 'ENABLED', '正常开放或可排班'),
('resource_status', 'DISABLED', '已停用', 'default', 2, 1, 'ENABLED', '暂停新预约，不静默删除已有预约'),

-- 预约类型
('reservation_type', 'VENUE_BOOKING', '场地预约', 'primary', 1, 1, 'ENABLED', '独立场地独占时段预约'),
('reservation_type', 'PRIVATE_TRAINING', '教练一对一', 'warning', 2, 1, 'ENABLED', '单名教练同一时段仅服务一名会员'),
('reservation_type', 'GROUP_CLASS', '团体课程', 'success', 3, 1, 'ENABLED', '已发布团课，按场次容量接受多人报名'),

-- 场次状态
('session_status', 'DRAFT', '草稿', 'default', 1, 1, 'ENABLED', '未发布，不占用资源且不对会员开放'),
('session_status', 'PUBLISHED', '已发布', 'success', 2, 1, 'ENABLED', '已生效并占用相应教练/场地资源'),
('session_status', 'CANCELLED', '已取消', 'danger', 3, 1, 'ENABLED', '已取消并释放资源'),
('session_status', 'FINISHED', '已结束', 'primary', 4, 1, 'ENABLED', '场次时间或授课已结束'),

-- 预约状态
('reservation_status', 'ACTIVE', '有效', 'success', 1, 1, 'ENABLED', '有效预约记录'),
('reservation_status', 'CANCELLED', '已取消', 'default', 2, 1, 'ENABLED', '已取消预约记录'),

-- 到课状态
('attendance_status', 'UNRECORDED', '未登记', 'default', 1, 1, 'ENABLED', '尚未登记，不自动视作缺席'),
('attendance_status', 'ATTENDED', '已到课', 'success', 2, 1, 'ENABLED', '教练或管理员已确认到课'),
('attendance_status', 'ABSENT', '缺席', 'danger', 3, 1, 'ENABLED', '教练或管理员已登记缺席'),

-- 授课状态
('teaching_status', 'PENDING', '待授课', 'default', 1, 1, 'ENABLED', '尚未完成授课登记'),
('teaching_status', 'COMPLETED', '已完成', 'success', 2, 1, 'ENABLED', '教练已登记授课完成'),

-- 审计操作类型
('audit_action', 'BIND_PROFILE', '身份档案绑定', 'primary', 1, 1, 'ENABLED', '使用一次性绑定码关联账号与档案'),
('audit_action', 'UPDATE_MEMBER_STATUS', '变更会员资格', 'warning', 2, 1, 'ENABLED', '调整会员资格状态或有效期'),
('audit_action', 'ADMIN_CANCEL_RESERVATION', '管理员取消预约', 'danger', 3, 1, 'ENABLED', '管理员受控取消单条会员预约'),
('audit_action', 'ADMIN_CANCEL_SESSION', '管理员整场取消', 'danger', 4, 1, 'ENABLED', '管理员取消整场团课并联动取消有效报名'),
('audit_action', 'CORRECT_ATTENDANCE', '更正到课记录', 'warning', 5, 1, 'ENABLED', '管理员异常更正学员到课状态'),
('audit_action', 'CORRECT_TEACHING', '更正授课记录', 'warning', 6, 1, 'ENABLED', '管理员异常更正授课完成备注或状态'),
('audit_action', 'UPDATE_DICT', '维护数据字典', 'primary', 7, 1, 'ENABLED', '新增、修改或启停数据字典项'),
('audit_action', 'UPDATE_CONFIG', '修改预约规则', 'primary', 8, 1, 'ENABLED', '调整营业时间、时段粒度或截止窗口')
ON DUPLICATE KEY UPDATE
    item_label = VALUES(item_label),
    tag_style = VALUES(tag_style),
    sort_order = VALUES(sort_order),
    remark = VALUES(remark);

-- 3. 门店营业与预约规则配置
INSERT INTO store_config (config_key, config_value, config_name, value_type, remark) VALUES
('store_timezone', 'Asia/Shanghai', '门店统一时区', 'STRING', '所有营业与预约时间统一按门店时区处理'),
('open_time', '08:00', '门店营业开始时间', 'TIME', 'HH:mm 格式'),
('close_time', '22:00', '门店营业结束时间', 'TIME', 'HH:mm 格式'),
('slot_duration_minutes', '60', '默认预约时段长度（分钟）', 'INT', '场地与一对一默认切分粒度'),
('max_advance_days', '7', '可提前预约天数', 'INT', '会员最多提前预约未来 N 天'),
('booking_cutoff_minutes', '30', '停止报名提前量（分钟）', 'INT', '距开始时间不足该分钟数不可新建预约'),
('cancel_cutoff_minutes', '120', '会员自助取消截止提前量（分钟）', 'INT', '距开始时间不足该分钟数不可自助取消')
ON DUPLICATE KEY UPDATE
    config_name = VALUES(config_name),
    value_type = VALUES(value_type),
    remark = VALUES(remark);

-- 4. 虚构演示用户与角色（仅用于本地演示与自动化测试，无真实个人信息）
INSERT INTO sys_user (id, openid, nickname, phone, status) VALUES
(1, 'dev_admin_001', '门店管理员', '13900000001', 'ENABLED'),
(2, 'dev_coach_001', '陈志远教练', '13900000002', 'ENABLED'),
(3, 'dev_coach_002', '周雅琳教练', '13900000003', 'ENABLED'),
(4, 'dev_member_001', '林晓明', '13800000001', 'ENABLED'),
(5, 'dev_member_002', '张晨', '13800000002', 'ENABLED'),
(6, 'dev_member_003', '王思琪', '13800000003', 'ENABLED'),
(7, 'dev_member_004', '赵明宇', '13800000004', 'ENABLED'),
(8, 'dev_member_005', '孙浩', '13800000005', 'ENABLED')
ON DUPLICATE KEY UPDATE nickname = VALUES(nickname), status = VALUES(status);

INSERT IGNORE INTO sys_user_role (user_id, role_code) VALUES
(1, 'ADMIN'),
(2, 'COACH'),
(3, 'COACH'),
(4, 'MEMBER'),
(5, 'MEMBER'),
(6, 'MEMBER'),
(7, 'MEMBER'),
(8, 'MEMBER');

-- 5. 虚构演示会员档案（含有效、冻结、已过期、待绑定 4 种状态样本）
INSERT INTO member_profile (id, user_id, member_no, name, gender, phone, status, valid_until, remark) VALUES
(1, 4, 'M20260001', '林晓明', '男', '13800000001', 'ACTIVE', DATE_ADD(CURDATE(), INTERVAL 180 DAY), '演示有效会员 1'),
(2, 5, 'M20260002', '张晨', '男', '13800000002', 'ACTIVE', DATE_ADD(CURDATE(), INTERVAL 180 DAY), '演示有效会员 2'),
(3, 6, 'M20260003', '王思琪', '女', '13800000003', 'ACTIVE', DATE_ADD(CURDATE(), INTERVAL 180 DAY), '演示有效会员 3'),
(4, 7, 'M20260004', '赵明宇', '男', '13800000004', 'FROZEN', DATE_ADD(CURDATE(), INTERVAL 90 DAY), '演示冻结状态会员'),
(5, 8, 'M20260005', '孙浩', '男', '13800000005', 'ACTIVE', DATE_SUB(CURDATE(), INTERVAL 5 DAY), '演示自动过期会员(valid_until已过期)'),
(6, NULL, 'M20260006', '刘悦', '女', '13800000006', 'ACTIVE', DATE_ADD(CURDATE(), INTERVAL 180 DAY), '未绑定微信档案，可用绑定码 M-DEMO01 体验绑定')
ON DUPLICATE KEY UPDATE name = VALUES(name), status = VALUES(status), valid_until = VALUES(valid_until);

-- 6. 虚构演示教练档案
INSERT INTO coach_profile (id, user_id, coach_no, name, phone, specialty, bio, status) VALUES
(1, 2, 'C20260001', '陈志远', '13900000002', '力量增肌 / 搏击操 / 体态矫正', '擅长基础力量训练、心肺燃脂与运动表现提升，注重动作安全规范。', 'ENABLED'),
(2, 3, 'C20260002', '周雅琳', '13900000003', '普拉提 / 瑜伽拉伸 / 核心塑形', '专注核心稳定、肩颈舒缓与柔韧性训练，课程节奏清晰易上手。', 'ENABLED')
ON DUPLICATE KEY UPDATE name = VALUES(name), specialty = VALUES(specialty), bio = VALUES(bio), status = VALUES(status);

-- 7. 演示一次性绑定码（未绑定会员 + 初始管理员备用码）
INSERT INTO binding_code (code, target_role, target_profile_id, status, expires_at, created_by) VALUES
('M-DEMO01', 'MEMBER', 6, 'UNUSED', DATE_ADD(NOW(), INTERVAL 365 DAY), 1),
('ADM-INIT01', 'ADMIN', NULL, 'UNUSED', DATE_ADD(NOW(), INTERVAL 365 DAY), 1)
ON DUPLICATE KEY UPDATE expires_at = VALUES(expires_at);

-- 8. 虚构演示场地（venue_type 关联数据字典）
INSERT INTO venue (id, venue_code, name, venue_type, description, capacity, status) VALUES
(1, 'V001', '独立训练室 A', 'PRIVATE_ROOM', '配备深蹲架、哑铃与功能性训练地垫，适合自主训练或私教。', 1, 'ENABLED'),
(2, 'V002', '多功能室 B', 'MULTI_ROOM', '适合核心普拉提、拉伸恢复及中小型团体课程。', 1, 'ENABLED'),
(3, 'V003', '操房 A', 'STUDIO', '宽敞镜面与音响配置，用于团体有氧课及开放独占练习。', 1, 'ENABLED')
ON DUPLICATE KEY UPDATE name = VALUES(name), venue_type = VALUES(venue_type), description = VALUES(description), status = VALUES(status);

-- 9. 虚构演示团课模板（course_category 关联数据字典）
INSERT INTO course_template (id, name, category_code, duration_minutes, description, status) VALUES
(1, '燃脂搏击操（高阶）', 'CARDIO', 60, '结合拳击与踢腿组合的高效心肺燃脂团体课程。', 'ENABLED'),
(2, '核心普拉提塑形', 'STRENGTH', 60, '强化深层核心肌群与脊柱稳定，改善体态。', 'ENABLED'),
(3, '肩颈舒缓瑜伽', 'YOGA', 60, '针对久坐人群的肩颈放松、呼吸调整与全身拉伸。', 'ENABLED')
ON DUPLICATE KEY UPDATE name = VALUES(name), category_code = VALUES(category_code), description = VALUES(description);

-- 10. 未来 3 天动态开放时段与演示团课（按当前日期生成，仅在表为空时写入，避免重复叠加）
INSERT INTO venue_open_slot (venue_id, slot_date, start_time, end_time, status)
SELECT v.id, d.dt, TIMESTAMP(d.dt, '09:00:00'), TIMESTAMP(d.dt, '21:00:00'), 'ENABLED'
FROM venue v
JOIN (
    SELECT DATE_ADD(CURDATE(), INTERVAL 1 DAY) AS dt
    UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 2 DAY)
    UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 3 DAY)
) d
WHERE NOT EXISTS (
    SELECT 1 FROM venue_open_slot vos
    WHERE vos.venue_id = v.id AND vos.slot_date = d.dt
);

INSERT INTO coach_available_slot (coach_id, slot_date, start_time, end_time, venue_id, status)
SELECT c.id, d.dt, TIMESTAMP(d.dt, '14:00:00'), TIMESTAMP(d.dt, '21:00:00'), NULL, 'ENABLED'
FROM coach_profile c
JOIN (
    SELECT DATE_ADD(CURDATE(), INTERVAL 1 DAY) AS dt
    UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 2 DAY)
    UNION ALL SELECT DATE_ADD(CURDATE(), INTERVAL 3 DAY)
) d
WHERE NOT EXISTS (
    SELECT 1 FROM coach_available_slot cas
    WHERE cas.coach_id = c.id AND cas.slot_date = d.dt
);

-- 演示已发布团课：明天 19:00-20:00 操房 A，陈志远教练，容量 10 人（发布即占用教练和场地）
INSERT INTO booking_session (
    id, session_type, course_template_id, title, coach_id, venue_id,
    start_time, end_time, capacity, booked_count, session_status, teaching_status, created_by
)
SELECT 1, 'GROUP_CLASS', 1, '燃脂搏击操（高阶）', 1, 3,
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '19:00:00'),
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '20:00:00'),
       10, 0, 'PUBLISHED', 'PENDING', 1
WHERE NOT EXISTS (SELECT 1 FROM booking_session WHERE id = 1);

-- 跨天幂等保鲜：若演示团课 1 尚无报名且已早于明天，自动滚动到明天 19:00-20:00
UPDATE booking_session
SET start_time = TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '19:00:00'),
    end_time = TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '20:00:00')
WHERE id = 1 AND session_status = 'PUBLISHED' AND booked_count = 0 AND teaching_status = 'PENDING'
  AND DATE(start_time) < DATE_ADD(CURDATE(), INTERVAL 1 DAY);

UPDATE resource_occupancy ro
JOIN booking_session bs ON bs.id = ro.session_id
SET ro.start_time = bs.start_time, ro.end_time = bs.end_time
WHERE ro.session_id = 1 AND ro.status = 'ACTIVE'
  AND (ro.start_time <> bs.start_time OR ro.end_time <> bs.end_time);

INSERT INTO resource_occupancy (session_id, resource_type, resource_id, start_time, end_time, status)
SELECT 1, 'COACH', 1,
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '19:00:00'),
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '20:00:00'),
       'ACTIVE'
WHERE EXISTS (SELECT 1 FROM booking_session WHERE id = 1 AND session_status = 'PUBLISHED')
  AND NOT EXISTS (SELECT 1 FROM resource_occupancy WHERE session_id = 1 AND resource_type = 'COACH');

INSERT INTO resource_occupancy (session_id, resource_type, resource_id, start_time, end_time, status)
SELECT 1, 'VENUE', 3,
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '19:00:00'),
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '20:00:00'),
       'ACTIVE'
WHERE EXISTS (SELECT 1 FROM booking_session WHERE id = 1 AND session_status = 'PUBLISHED')
  AND NOT EXISTS (SELECT 1 FROM resource_occupancy WHERE session_id = 1 AND resource_type = 'VENUE');

-- 演示第二场已发布团课：后天 20:00-21:00 多功能室 B，周雅琳教练，容量 8 人
INSERT INTO booking_session (
    id, session_type, course_template_id, title, coach_id, venue_id,
    start_time, end_time, capacity, booked_count, session_status, teaching_status, created_by
)
SELECT 2, 'GROUP_CLASS', 2, '核心普拉提塑形', 2, 2,
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 2 DAY), '20:00:00'),
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 2 DAY), '21:00:00'),
       8, 0, 'PUBLISHED', 'PENDING', 1
WHERE NOT EXISTS (SELECT 1 FROM booking_session WHERE id = 2);

-- 跨天幂等保鲜：若演示团课 2 尚无报名且已早于后天，自动滚动到后天 20:00-21:00
UPDATE booking_session
SET start_time = TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 2 DAY), '20:00:00'),
    end_time = TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 2 DAY), '21:00:00')
WHERE id = 2 AND session_status = 'PUBLISHED' AND booked_count = 0 AND teaching_status = 'PENDING'
  AND DATE(start_time) < DATE_ADD(CURDATE(), INTERVAL 2 DAY);

UPDATE resource_occupancy ro
JOIN booking_session bs ON bs.id = ro.session_id
SET ro.start_time = bs.start_time, ro.end_time = bs.end_time
WHERE ro.session_id = 2 AND ro.status = 'ACTIVE'
  AND (ro.start_time <> bs.start_time OR ro.end_time <> bs.end_time);

INSERT INTO resource_occupancy (session_id, resource_type, resource_id, start_time, end_time, status)
SELECT 2, 'COACH', 2,
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 2 DAY), '20:00:00'),
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 2 DAY), '21:00:00'),
       'ACTIVE'
WHERE EXISTS (SELECT 1 FROM booking_session WHERE id = 2 AND session_status = 'PUBLISHED')
  AND NOT EXISTS (SELECT 1 FROM resource_occupancy WHERE session_id = 2 AND resource_type = 'COACH');

INSERT INTO resource_occupancy (session_id, resource_type, resource_id, start_time, end_time, status)
SELECT 2, 'VENUE', 2,
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 2 DAY), '20:00:00'),
       TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 2 DAY), '21:00:00'),
       'ACTIVE'
WHERE EXISTS (SELECT 1 FROM booking_session WHERE id = 2 AND session_status = 'PUBLISHED')
  AND NOT EXISTS (SELECT 1 FROM resource_occupancy WHERE session_id = 2 AND resource_type = 'VENUE');
