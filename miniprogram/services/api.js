const { request } = require('./request');

/**
 * 全量后端 API 接口封装（与 server/controller 100% 对齐）
 */
const api = {
  // ==================== 健康检查与公共配置 ====================
  health: {
    check() {
      return request({ url: '/api/health', method: 'GET', skipAuthRedirect: true });
    }
  },

  dict: {
    getAllEnabled() {
      return request({ url: '/api/dicts', method: 'GET', skipAuthRedirect: true });
    },
    getByType(dictCode) {
      return request({ url: `/api/dicts/${encodeURIComponent(dictCode)}`, method: 'GET', skipAuthRedirect: true });
    }
  },

  config: {
    getBookingRules() {
      return request({ url: '/api/config/booking-rules', method: 'GET', skipAuthRedirect: true });
    }
  },

  // ==================== 认证、身份绑定与本人资料 ====================
  auth: {
    wechatLogin(payload) {
      return request({
        url: '/api/auth/wechat-login',
        method: 'POST',
        data: payload,
        skipAuthRedirect: true,
        lockKey: 'auth:wechat-login'
      });
    },
    devLogin(openid, nickname) {
      return request({
        url: '/api/auth/dev-login',
        method: 'POST',
        data: { openid, nickname },
        skipAuthRedirect: true,
        lockKey: 'auth:dev-login'
      });
    },
    logout() {
      return request({
        url: '/api/auth/logout',
        method: 'POST',
        skipAuthRedirect: true,
        lockKey: 'auth:logout'
      });
    },
    bindProfile(code) {
      return request({
        url: '/api/auth/bind-profile',
        method: 'POST',
        data: { code },
        lockKey: 'auth:bind-profile'
      });
    },
    getMe(options = {}) {
      return request(Object.assign({ url: '/api/me', method: 'GET' }, options));
    },
    updateMyProfile(payload) {
      return request({
        url: '/api/me/profile',
        method: 'PUT',
        data: payload,
        lockKey: 'auth:update-profile'
      });
    }
  },

  // ==================== 会员公开目录与可约时段 ====================
  catalog: {
    listVenues(venueType) {
      return request({
        url: '/api/venues',
        method: 'GET',
        params: { venueType }
      });
    },
    getVenueSlots(venueId, date) {
      return request({
        url: `/api/venues/${venueId}/slots`,
        method: 'GET',
        params: { date }
      });
    },
    listCoaches(keyword) {
      return request({
        url: '/api/coaches',
        method: 'GET',
        params: { keyword }
      });
    },
    getCoachSlots(coachId, date) {
      return request({
        url: `/api/coaches/${coachId}/slots`,
        method: 'GET',
        params: { date }
      });
    },
    listClassSessions(params) {
      return request({
        url: '/api/class-sessions',
        method: 'GET',
        params
      });
    },
    getClassSessionDetail(sessionId) {
      return request({
        url: `/api/class-sessions/${sessionId}`,
        method: 'GET'
      });
    }
  },

  // ==================== 会员预约、取消与授课记录 ====================
  reservation: {
    create(payload) {
      const key = payload && payload.idempotencyKey ? payload.idempotencyKey : '';
      return request({
        url: '/api/reservations',
        method: 'POST',
        data: payload,
        header: key ? { 'Idempotency-Key': key } : {},
        lockKey: `reservation:create:${key || 'default'}`
      });
    },
    listMine(params) {
      return request({
        url: '/api/me/reservations',
        method: 'GET',
        params
      });
    },
    getMyDetail(id) {
      return request({
        url: `/api/me/reservations/${id}`,
        method: 'GET'
      });
    },
    cancelMine(id, payload) {
      return request({
        url: `/api/me/reservations/${id}/cancel`,
        method: 'POST',
        data: payload || {},
        lockKey: `reservation:cancel:${id}`
      });
    },
    listMyTrainingRecords(params) {
      return request({
        url: '/api/me/training-records',
        method: 'GET',
        params
      });
    }
  },

  // ==================== 教练端课表、名单、到课与授课完成 ====================
  coach: {
    getSchedule(params) {
      return request({
        url: '/api/coach/schedule',
        method: 'GET',
        params
      });
    },
    getSessionMembers(sessionId) {
      return request({
        url: `/api/coach/sessions/${sessionId}/members`,
        method: 'GET'
      });
    },
    markAttendance(reservationId, attendanceStatus) {
      return request({
        url: `/api/coach/reservations/${reservationId}/attendance`,
        method: 'PUT',
        data: { attendanceStatus },
        lockKey: `coach:attendance:${reservationId}`
      });
    },
    completeTeaching(sessionId, summary) {
      return request({
        url: `/api/coach/sessions/${sessionId}/complete`,
        method: 'POST',
        data: { summary },
        lockKey: `coach:complete:${sessionId}`
      });
    },
    getHistory(params) {
      return request({
        url: '/api/coach/history',
        method: 'GET',
        params
      });
    }
  },

  // ==================== 管理端全量接口 ====================
  admin: {
    // 会员档案
    listMembers(params) {
      return request({ url: '/api/admin/members', method: 'GET', params });
    },
    createMember(payload) {
      return request({
        url: '/api/admin/members',
        method: 'POST',
        data: payload,
        lockKey: 'admin:create-member'
      });
    },
    updateMember(id, payload) {
      return request({
        url: `/api/admin/members/${id}`,
        method: 'PUT',
        data: payload,
        lockKey: `admin:update-member:${id}`
      });
    },
    createMemberBindingCode(id, expireHours) {
      return request({
        url: `/api/admin/members/${id}/binding-code`,
        method: 'POST',
        params: { expireHours },
        lockKey: `admin:member-bind-code:${id}`
      });
    },

    // 教练档案与排班
    listCoaches(params) {
      return request({ url: '/api/admin/coaches', method: 'GET', params });
    },
    createCoach(payload) {
      return request({
        url: '/api/admin/coaches',
        method: 'POST',
        data: payload,
        lockKey: 'admin:create-coach'
      });
    },
    updateCoach(id, payload) {
      return request({
        url: `/api/admin/coaches/${id}`,
        method: 'PUT',
        data: payload,
        lockKey: `admin:update-coach:${id}`
      });
    },
    createCoachBindingCode(id, expireHours) {
      return request({
        url: `/api/admin/coaches/${id}/binding-code`,
        method: 'POST',
        params: { expireHours },
        lockKey: `admin:coach-bind-code:${id}`
      });
    },
    listCoachSlots(params) {
      return request({ url: '/api/admin/coach-slots', method: 'GET', params });
    },
    createCoachSlot(payload) {
      return request({
        url: '/api/admin/coach-slots',
        method: 'POST',
        data: payload,
        lockKey: 'admin:create-coach-slot'
      });
    },
    updateCoachSlotStatus(id, status) {
      return request({
        url: `/api/admin/coach-slots/${id}/status`,
        method: 'PUT',
        data: { status },
        lockKey: `admin:coach-slot-status:${id}`
      });
    },

    // 场地与开放时段
    listVenues(params) {
      return request({ url: '/api/admin/venues', method: 'GET', params });
    },
    createVenue(payload) {
      return request({
        url: '/api/admin/venues',
        method: 'POST',
        data: payload,
        lockKey: 'admin:create-venue'
      });
    },
    updateVenue(id, payload) {
      return request({
        url: `/api/admin/venues/${id}`,
        method: 'PUT',
        data: payload,
        lockKey: `admin:update-venue:${id}`
      });
    },
    listVenueSlots(params) {
      return request({ url: '/api/admin/venue-slots', method: 'GET', params });
    },
    createVenueSlot(payload) {
      return request({
        url: '/api/admin/venue-slots',
        method: 'POST',
        data: payload,
        lockKey: 'admin:create-venue-slot'
      });
    },
    updateVenueSlotStatus(id, status) {
      return request({
        url: `/api/admin/venue-slots/${id}/status`,
        method: 'PUT',
        data: { status },
        lockKey: `admin:venue-slot-status:${id}`
      });
    },

    // 团课模板与场次
    listCourseTemplates(params) {
      return request({ url: '/api/admin/course-templates', method: 'GET', params });
    },
    createCourseTemplate(payload) {
      return request({
        url: '/api/admin/course-templates',
        method: 'POST',
        data: payload,
        lockKey: 'admin:create-template'
      });
    },
    updateCourseTemplate(id, payload) {
      return request({
        url: `/api/admin/course-templates/${id}`,
        method: 'PUT',
        data: payload,
        lockKey: `admin:update-template:${id}`
      });
    },
    listClassSessions(params) {
      return request({ url: '/api/admin/class-sessions', method: 'GET', params });
    },
    createClassSession(payload) {
      return request({
        url: '/api/admin/class-sessions',
        method: 'POST',
        data: payload,
        lockKey: 'admin:create-session'
      });
    },
    updateDraftClassSession(id, payload) {
      return request({
        url: `/api/admin/class-sessions/${id}`,
        method: 'PUT',
        data: payload,
        lockKey: `admin:update-session:${id}`
      });
    },
    publishClassSession(id) {
      return request({
        url: `/api/admin/class-sessions/${id}/publish`,
        method: 'POST',
        lockKey: `admin:publish-session:${id}`
      });
    },
    cancelClassSession(id, payload) {
      return request({
        url: `/api/admin/class-sessions/${id}/cancel`,
        method: 'POST',
        data: payload,
        lockKey: `admin:cancel-session:${id}`
      });
    },

    // 门店预约与授课记录管理
    listReservations(params) {
      return request({ url: '/api/admin/reservations', method: 'GET', params });
    },
    cancelReservation(id, payload) {
      return request({
        url: `/api/admin/reservations/${id}/cancel`,
        method: 'POST',
        data: payload,
        lockKey: `admin:cancel-reservation:${id}`
      });
    },
    correctAttendance(id, payload) {
      return request({
        url: `/api/admin/reservations/${id}/attendance`,
        method: 'PUT',
        data: payload,
        lockKey: `admin:correct-attendance:${id}`
      });
    },
    correctTeaching(sessionId, payload) {
      return request({
        url: `/api/admin/sessions/${sessionId}/teaching`,
        method: 'PUT',
        data: payload,
        lockKey: `admin:correct-teaching:${sessionId}`
      });
    },
    listTeachingRecords(params) {
      return request({ url: '/api/admin/teaching-records', method: 'GET', params });
    },

    // 系统管理：数据字典、预约规则配置、审计日志、通用绑定码
    listDictTypes() {
      return request({ url: '/api/admin/system/dicts/types', method: 'GET' });
    },
    listDictItems(dictCode) {
      return request({ url: `/api/admin/system/dicts/${encodeURIComponent(dictCode)}/items`, method: 'GET' });
    },
    createDictItem(dictCode, payload) {
      return request({
        url: `/api/admin/system/dicts/${encodeURIComponent(dictCode)}/items`,
        method: 'POST',
        data: payload,
        lockKey: `admin:create-dict:${dictCode}`
      });
    },
    updateDictItem(id, payload) {
      return request({
        url: `/api/admin/system/dicts/items/${id}`,
        method: 'PUT',
        data: payload,
        lockKey: `admin:update-dict:${id}`
      });
    },
    deleteDictItem(id) {
      return request({
        url: `/api/admin/system/dicts/items/${id}`,
        method: 'DELETE',
        lockKey: `admin:delete-dict:${id}`
      });
    },
    listConfigs() {
      return request({ url: '/api/admin/system/configs', method: 'GET' });
    },
    updateConfigs(configsMap) {
      return request({
        url: '/api/admin/system/configs',
        method: 'PUT',
        data: { configs: configsMap },
        lockKey: 'admin:update-configs'
      });
    },
    listAuditLogs(params) {
      return request({ url: '/api/admin/system/audit-logs', method: 'GET', params });
    },
    generateBindingCode(payload) {
      return request({
        url: '/api/admin/auth/binding-codes',
        method: 'POST',
        data: payload,
        lockKey: 'admin:generate-binding-code'
      });
    }
  }
};

module.exports = api;
