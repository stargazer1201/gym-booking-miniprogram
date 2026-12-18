-- ============================================================================
-- 健身房会员预约管理微信小程序 - 数据库全套建表脚本 (MySQL 8.0 / 9.0, InnoDB, utf8mb4)
-- 门店统一时区约定：Asia/Shanghai
-- 时间区间冲突约定：左闭右开 [start_time, end_time)
-- ============================================================================

CREATE TABLE IF NOT EXISTS sys_dict_type (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    dict_code VARCHAR(64) NOT NULL COMMENT '字典类型编码',
    dict_name VARCHAR(64) NOT NULL COMMENT '字典类型名称',
    category VARCHAR(32) NOT NULL COMMENT '分类：BUSINESS_CATEGORY(业务分类) / SYSTEM_STATUS(系统状态)',
    is_system TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否系统内置(1=禁止删除类型)',
    status VARCHAR(32) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
    remark VARCHAR(255) NULL COMMENT '说明',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_dict_type_code (dict_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数据字典类型表';

CREATE TABLE IF NOT EXISTS sys_dict_item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    dict_code VARCHAR(64) NOT NULL COMMENT '所属字典类型编码',
    item_code VARCHAR(64) NOT NULL COMMENT '字典项编码',
    item_label VARCHAR(64) NOT NULL COMMENT '中文展示名称',
    tag_style VARCHAR(32) NOT NULL DEFAULT 'default' COMMENT '前端标签风格：primary/success/warning/danger/default',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '排序号(升序)',
    is_system TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否系统内置项(1=锁定编码不可删，允许改展示名/颜色/排序)',
    status VARCHAR(32) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
    remark VARCHAR(255) NULL COMMENT '说明',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_dict_item (dict_code, item_code),
    KEY idx_sys_dict_item_code_sort (dict_code, status, sort_order),
    CONSTRAINT fk_dict_item_type FOREIGN KEY (dict_code) REFERENCES sys_dict_type (dict_code) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数据字典项表';

CREATE TABLE IF NOT EXISTS store_config (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    config_key VARCHAR(64) NOT NULL COMMENT '配置键',
    config_value VARCHAR(128) NOT NULL COMMENT '配置值',
    config_name VARCHAR(64) NOT NULL COMMENT '配置名称',
    value_type VARCHAR(32) NOT NULL DEFAULT 'STRING' COMMENT '值类型：STRING / INT / TIME',
    remark VARCHAR(255) NULL COMMENT '说明',
    updated_by BIGINT NULL COMMENT '最后更新人用户ID',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_store_config_key (config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='门店营业与预约规则配置表';

CREATE TABLE IF NOT EXISTS sys_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    openid VARCHAR(128) NOT NULL COMMENT '微信用户唯一标识(不公开返回)',
    nickname VARCHAR(64) NOT NULL DEFAULT '' COMMENT '展示昵称',
    avatar_url VARCHAR(255) NULL COMMENT '头像地址',
    phone VARCHAR(32) NULL COMMENT '联系电话',
    status VARCHAR(32) NOT NULL DEFAULT 'ENABLED' COMMENT '账号状态：ENABLED / DISABLED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_user_openid (openid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统用户账号表';

CREATE TABLE IF NOT EXISTS sys_user_role (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '用户ID',
    role_code VARCHAR(32) NOT NULL COMMENT '角色编码：MEMBER / COACH / ADMIN',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_user_role (user_id, role_code),
    CONSTRAINT fk_user_role_user FOREIGN KEY (user_id) REFERENCES sys_user (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色授权表';

CREATE TABLE IF NOT EXISTS user_session (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    token VARCHAR(128) NOT NULL COMMENT '服务端签发会话令牌',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    expires_at DATETIME NOT NULL COMMENT '过期时间',
    revoked TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已注销(0=有效,1=已注销)',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_session_token (token),
    KEY idx_user_session_user (user_id, revoked, expires_at),
    CONSTRAINT fk_session_user FOREIGN KEY (user_id) REFERENCES sys_user (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户登录会话表';

CREATE TABLE IF NOT EXISTS member_profile (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NULL COMMENT '关联微信用户ID',
    member_no VARCHAR(32) NOT NULL COMMENT '会员编号',
    name VARCHAR(64) NOT NULL COMMENT '会员姓名',
    gender VARCHAR(16) NULL COMMENT '性别',
    phone VARCHAR(32) NULL COMMENT '联系电话',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT '管理状态：ACTIVE / FROZEN / DISABLED(过期由valid_until实时派生EXPIRED)',
    valid_until DATE NOT NULL COMMENT '会员有效期截止日(含当日)',
    remark VARCHAR(255) NULL COMMENT '备注',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_member_no (member_no),
    UNIQUE KEY uk_member_user_id (user_id),
    KEY idx_member_status_valid (status, valid_until),
    CONSTRAINT fk_member_user FOREIGN KEY (user_id) REFERENCES sys_user (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会员档案表(同时作为会员级并发锁稳定行)';

CREATE TABLE IF NOT EXISTS coach_profile (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NULL COMMENT '关联微信用户ID',
    coach_no VARCHAR(32) NOT NULL COMMENT '教练编号',
    name VARCHAR(64) NOT NULL COMMENT '教练姓名',
    phone VARCHAR(32) NULL COMMENT '联系电话(仅管理员可见)',
    specialty VARCHAR(128) NULL COMMENT '擅长领域',
    bio VARCHAR(500) NULL COMMENT '公开简介',
    avatar_url VARCHAR(255) NULL COMMENT '公开头像',
    status VARCHAR(32) NOT NULL DEFAULT 'ENABLED' COMMENT '资源状态：ENABLED / DISABLED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_coach_no (coach_no),
    UNIQUE KEY uk_coach_user_id (user_id),
    KEY idx_coach_status (status),
    CONSTRAINT fk_coach_user FOREIGN KEY (user_id) REFERENCES sys_user (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='教练档案表(同时作为教练级并发锁稳定行)';

CREATE TABLE IF NOT EXISTS binding_code (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    code VARCHAR(32) NOT NULL COMMENT '一次性绑定码',
    target_role VARCHAR(32) NOT NULL COMMENT '目标角色：MEMBER / COACH / ADMIN',
    target_profile_id BIGINT NULL COMMENT '目标档案ID(会员或教练ID，管理员可为空)',
    status VARCHAR(32) NOT NULL DEFAULT 'UNUSED' COMMENT '状态：UNUSED / USED / REVOKED',
    expires_at DATETIME NOT NULL COMMENT '失效时间',
    used_by_user_id BIGINT NULL COMMENT '使用该码的用户ID',
    used_at DATETIME NULL COMMENT '使用时间',
    created_by BIGINT NULL COMMENT '生成人用户ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_binding_code (code),
    KEY idx_binding_target (target_role, target_profile_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='一次性身份档案绑定码表';

CREATE TABLE IF NOT EXISTS venue (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    venue_code VARCHAR(32) NOT NULL COMMENT '场地编码',
    name VARCHAR(64) NOT NULL COMMENT '场地名称',
    venue_type VARCHAR(64) NOT NULL COMMENT '场地类型编码(来自sys_dict_item.venue_type)',
    description VARCHAR(500) NULL COMMENT '场地用途说明',
    capacity INT NOT NULL DEFAULT 1 COMMENT '独立预约容量(默认独占=1)',
    status VARCHAR(32) NOT NULL DEFAULT 'ENABLED' COMMENT '资源状态：ENABLED / DISABLED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_venue_code (venue_code),
    KEY idx_venue_type_status (venue_type, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='可独立预约场地表(同时作为场地级并发锁稳定行)';

CREATE TABLE IF NOT EXISTS coach_available_slot (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    coach_id BIGINT NOT NULL COMMENT '教练ID',
    slot_date DATE NOT NULL COMMENT '排班日期',
    start_time DATETIME NOT NULL COMMENT '可用开始时间',
    end_time DATETIME NOT NULL COMMENT '可用结束时间',
    venue_id BIGINT NULL COMMENT '可选绑定场地ID(为空表示一对一不强制独占房间)',
    status VARCHAR(32) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_coach_avail_query (coach_id, slot_date, status, start_time),
    CONSTRAINT fk_coach_avail_coach FOREIGN KEY (coach_id) REFERENCES coach_profile (id),
    CONSTRAINT fk_coach_avail_venue FOREIGN KEY (venue_id) REFERENCES venue (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='教练可用排班时段表(可约范围，不代表已占用)';

CREATE TABLE IF NOT EXISTS venue_open_slot (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    venue_id BIGINT NOT NULL COMMENT '场地ID',
    slot_date DATE NOT NULL COMMENT '开放日期',
    start_time DATETIME NOT NULL COMMENT '开放开始时间',
    end_time DATETIME NOT NULL COMMENT '开放结束时间',
    status VARCHAR(32) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_venue_open_query (venue_id, slot_date, status, start_time),
    CONSTRAINT fk_venue_open_venue FOREIGN KEY (venue_id) REFERENCES venue (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='场地开放时段表(可约范围，不代表已占用)';

CREATE TABLE IF NOT EXISTS course_template (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(64) NOT NULL COMMENT '课程名称',
    category_code VARCHAR(64) NOT NULL COMMENT '课程分类编码(来自sys_dict_item.course_category)',
    duration_minutes INT NOT NULL DEFAULT 60 COMMENT '建议时长(分钟)',
    description VARCHAR(500) NULL COMMENT '课程简介',
    status VARCHAR(32) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_course_template_cat (category_code, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团体课程模板表';

CREATE TABLE IF NOT EXISTS booking_session (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_type VARCHAR(32) NOT NULL COMMENT '场次类型：VENUE_BOOKING / PRIVATE_TRAINING / GROUP_CLASS',
    course_template_id BIGINT NULL COMMENT '团课模板ID',
    title VARCHAR(100) NOT NULL COMMENT '场次展示标题',
    coach_id BIGINT NULL COMMENT '授课教练ID(团课与一对一必填)',
    venue_id BIGINT NULL COMMENT '占用场地ID(团课与场地预约必填，一对一可选)',
    start_time DATETIME NOT NULL COMMENT '开始时间(含)',
    end_time DATETIME NOT NULL COMMENT '结束时间(不含，左闭右开)',
    capacity INT NOT NULL DEFAULT 1 COMMENT '容量上限(团课为人数上限，一对一与独占场地为1)',
    booked_count INT NOT NULL DEFAULT 0 COMMENT '当前有效报名人数',
    session_status VARCHAR(32) NOT NULL DEFAULT 'DRAFT' COMMENT '场次状态：DRAFT / PUBLISHED / CANCELLED / FINISHED',
    teaching_status VARCHAR(32) NOT NULL DEFAULT 'PENDING' COMMENT '授课状态：PENDING / COMPLETED',
    cancel_reason VARCHAR(255) NULL COMMENT '取消原因',
    cancelled_by BIGINT NULL COMMENT '取消操作者用户ID',
    cancelled_at DATETIME NULL COMMENT '取消时间',
    created_by BIGINT NULL COMMENT '创建人用户ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_session_type_status_time (session_type, session_status, start_time, end_time),
    KEY idx_session_coach_time (coach_id, session_status, start_time),
    KEY idx_session_venue_time (venue_id, session_status, start_time),
    CONSTRAINT fk_session_template FOREIGN KEY (course_template_id) REFERENCES course_template (id),
    CONSTRAINT fk_session_coach FOREIGN KEY (coach_id) REFERENCES coach_profile (id),
    CONSTRAINT fk_session_venue FOREIGN KEY (venue_id) REFERENCES venue (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='统一预约场次表(团课/一对一/场地独占)';

CREATE TABLE IF NOT EXISTS resource_occupancy (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id BIGINT NOT NULL COMMENT '关联场次ID',
    resource_type VARCHAR(32) NOT NULL COMMENT '资源类型：COACH / VENUE',
    resource_id BIGINT NOT NULL COMMENT '资源ID(coach_profile.id 或 venue.id)',
    start_time DATETIME NOT NULL COMMENT '占用开始时间(含)',
    end_time DATETIME NOT NULL COMMENT '占用结束时间(不含)',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT '占用状态：ACTIVE / RELEASED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_occupancy_conflict (resource_type, resource_id, status, start_time, end_time),
    KEY idx_occupancy_session (session_id, status),
    CONSTRAINT fk_occupancy_session FOREIGN KEY (session_id) REFERENCES booking_session (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='统一资源时间占用表(三类预约共用冲突校验)';

CREATE TABLE IF NOT EXISTS reservation (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    reservation_no VARCHAR(32) NOT NULL COMMENT '预约单号',
    session_id BIGINT NOT NULL COMMENT '关联场次ID',
    member_id BIGINT NOT NULL COMMENT '会员档案ID',
    reservation_type VARCHAR(32) NOT NULL COMMENT '预约类型：VENUE_BOOKING / PRIVATE_TRAINING / GROUP_CLASS',
    start_time DATETIME NOT NULL COMMENT '预约开始时间(含)',
    end_time DATETIME NOT NULL COMMENT '预约结束时间(不含)',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT '预约状态：ACTIVE / CANCELLED',
    active_unique_key VARCHAR(64) NULL COMMENT '有效预约防重键(ACTIVE时为memberId_sessionId，取消后置NULL以支持重新报名)',
    attendance_status VARCHAR(32) NOT NULL DEFAULT 'UNRECORDED' COMMENT '到课状态：UNRECORDED / ATTENDED / ABSENT',
    attendance_updated_by BIGINT NULL COMMENT '到课登记操作者用户ID',
    attendance_updated_at DATETIME NULL COMMENT '到课登记时间',
    member_remark VARCHAR(255) NULL COMMENT '会员预约备注',
    cancel_reason_code VARCHAR(64) NULL COMMENT '取消原因字典编码',
    cancel_reason VARCHAR(255) NULL COMMENT '取消说明',
    cancelled_by BIGINT NULL COMMENT '取消人用户ID',
    cancelled_at DATETIME NULL COMMENT '取消时间',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_reservation_no (reservation_no),
    UNIQUE KEY uk_reservation_active_member_session (active_unique_key),
    KEY idx_reservation_member_time (member_id, status, start_time, end_time),
    KEY idx_reservation_session_status (session_id, status),
    CONSTRAINT fk_reservation_session FOREIGN KEY (session_id) REFERENCES booking_session (id),
    CONSTRAINT fk_reservation_member FOREIGN KEY (member_id) REFERENCES member_profile (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会员预约记录表';

CREATE TABLE IF NOT EXISTS idempotency_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '请求用户ID',
    operation VARCHAR(64) NOT NULL COMMENT '操作标识(如CREATE_RESERVATION)',
    idempotency_key VARCHAR(128) NOT NULL COMMENT '客户端幂等请求标识',
    request_hash VARCHAR(64) NOT NULL COMMENT '请求参数SHA-256摘要(防同Key不同参)',
    result_id BIGINT NULL COMMENT '业务结果主键ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_idempotency (user_id, operation, idempotency_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='写操作幂等记录表';

CREATE TABLE IF NOT EXISTS teaching_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id BIGINT NOT NULL COMMENT '关联授课场次ID(仅团课/一对一)',
    coach_id BIGINT NOT NULL COMMENT '负责教练ID',
    teaching_status VARCHAR(32) NOT NULL DEFAULT 'COMPLETED' COMMENT '授课状态：COMPLETED',
    summary VARCHAR(500) NULL COMMENT '授课完成备注',
    recorded_by BIGINT NOT NULL COMMENT '登记人用户ID',
    recorded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT NULL COMMENT '最后更正人用户ID',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_teaching_session (session_id),
    KEY idx_teaching_coach (coach_id, recorded_at),
    CONSTRAINT fk_teaching_session FOREIGN KEY (session_id) REFERENCES booking_session (id),
    CONSTRAINT fk_teaching_coach FOREIGN KEY (coach_id) REFERENCES coach_profile (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='教练授课完成记录表';

CREATE TABLE IF NOT EXISTS audit_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    operator_user_id BIGINT NULL COMMENT '操作人用户ID',
    operator_role VARCHAR(32) NULL COMMENT '操作人当时角色',
    action VARCHAR(64) NOT NULL COMMENT '操作动作编码',
    target_type VARCHAR(64) NOT NULL COMMENT '目标对象类型',
    target_id VARCHAR(64) NOT NULL COMMENT '目标对象ID',
    result VARCHAR(32) NOT NULL DEFAULT 'SUCCESS' COMMENT '执行结果：SUCCESS / FAILED',
    reason VARCHAR(255) NULL COMMENT '操作或更正原因',
    detail_json TEXT NULL COMMENT '变更摘要JSON(不含密钥)',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_audit_target (target_type, target_id),
    KEY idx_audit_action_time (action, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='关键操作审计留痕表';
