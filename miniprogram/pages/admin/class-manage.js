const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { getOffsetDateStr, formatDateAndRange, extractDateStr, extractTimeHM, toIsoLocalDateTime } = require('../../utils/time');

Page({
  data: {
    activeTab: 'sessions', // 'sessions' | 'templates'
    loading: true,
    error: '',
    sessionStatusDicts: [],
    courseCategories: [],
    resourceStatusDicts: [],
    cancelReasons: [],
    selectedSessionStatus: '',
    filterDate: '',
    sessions: [],
    templates: [],
    coaches: [],
    venues: [],
    // 场次表单弹窗
    showSessionPopup: false,
    editingSessionId: null,
    templateNames: [],
    coachNames: [],
    venueNames: [],
    sessionForm: {
      templateIndex: 0,
      title: '',
      coachIndex: 0,
      venueIndex: 0,
      date: '',
      startHM: '19:00',
      endHM: '20:00',
      capacity: '10',
      publishImmediately: true
    },
    savingSession: false,
    // 整场取消弹窗
    showCancelPopup: false,
    cancellingSession: null,
    cancelReasonCode: '',
    cancelReasonText: '',
    cancelling: false,
    // 模板表单弹窗
    showTemplatePopup: false,
    editingTemplateId: null,
    templateForm: {
      name: '',
      categoryCode: '',
      durationMinutes: '60',
      description: '',
      status: 'ENABLED'
    },
    savingTemplate: false
  },

  onShow() {
    this.initPage();
  },

  onPullDownRefresh() {
    this.loadCurrentTab().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  initPage() {
    authService
      .ensurePageAuth('ADMIN')
      .then(() =>
        Promise.all([
          dictService.loadDicts(true),
          api.admin.listCoaches({ status: 'ENABLED' }).catch(() => ({ data: [] })),
          api.admin.listVenues({ status: 'ENABLED' }).catch(() => ({ data: [] })),
          api.admin.listCourseTemplates().catch(() => ({ data: [] }))
        ])
      )
      .then(([, coachesRes, venuesRes, tplRes]) => {
        const coaches = (coachesRes && coachesRes.data) || [];
        const venues = (venuesRes && venuesRes.data) || [];
        const templates = (tplRes && tplRes.data) || [];
        const cancelReasons = dictService.getDictItems('cancel_reason_type');

        this.setData({
          sessionStatusDicts: dictService.getDictItems('session_status'),
          courseCategories: dictService.getDictItems('course_category'),
          resourceStatusDicts: dictService.getDictItems('resource_status'),
          cancelReasons,
          coaches,
          venues,
          templates,
          coachNames: coaches.map((c) => `${c.name}（${c.coachNo}）`),
          venueNames: venues.map((v) => `${v.name}（${v.venueCode}）`),
          templateNames: templates.map((t) => t.name)
        });
        return this.loadCurrentTab();
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({ loading: false, error: (err && err.message) || '加载团课管理失败' });
      });
  },

  loadCurrentTab() {
    if (this.data.activeTab === 'templates') {
      return this.loadTemplates();
    }
    return this.loadSessions();
  },

  loadSessions() {
    this.setData({ loading: true, error: '' });
    return api.admin
      .listClassSessions({
        sessionDate: this.data.filterDate || undefined,
        sessionStatus: this.data.selectedSessionStatus || undefined
      })
      .then((res) => {
        const list = ((res && res.data) || []).map((s) =>
          Object.assign({}, s, { timeRangeText: formatDateAndRange(s.startTime, s.endTime) })
        );
        this.setData({ sessions: list, loading: false });
      })
      .catch((err) => {
        this.setData({ loading: false, error: (err && err.message) || '加载团课场次失败' });
      });
  },

  loadTemplates() {
    this.setData({ loading: true, error: '' });
    return api.admin
      .listCourseTemplates()
      .then((res) => {
        const templates = (res && res.data) || [];
        this.setData({
          templates,
          templateNames: templates.map((t) => t.name),
          loading: false
        });
      })
      .catch((err) => {
        this.setData({ loading: false, error: (err && err.message) || '加载课程模板失败' });
      });
  },

  onSwitchTab(e) {
    const { tab } = e.currentTarget.dataset;
    if (!tab || tab === this.data.activeTab) return;
    this.setData({ activeTab: tab });
    this.loadCurrentTab();
  },

  onSelectSessionStatus(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedSessionStatus) return;
    this.setData({ selectedSessionStatus: code });
    this.loadSessions();
  },

  onFilterDateChange(e) {
    this.setData({ filterDate: e.detail.value });
    this.loadSessions();
  },

  clearFilterDate() {
    this.setData({ filterDate: '' });
    this.loadSessions();
  },

  // ==================== 场次新建 / 编辑草稿 / 发布 / 整场取消 ====================

  openCreateSession() {
    if (!this.data.templates.length || !this.data.coaches.length || !this.data.venues.length) {
      wx.showToast({ title: '请先确保存在启用中的模板、教练和场地', icon: 'none' });
      return;
    }
    this.setData({
      showSessionPopup: true,
      editingSessionId: null,
      sessionForm: {
        templateIndex: 0,
        title: this.data.templates[0].name || '',
        coachIndex: 0,
        venueIndex: 0,
        date: getOffsetDateStr(1),
        startHM: '19:00',
        endHM: '20:00',
        capacity: '10',
        publishImmediately: true
      }
    });
  },

  openEditDraftSession(e) {
    const { index } = e.currentTarget.dataset;
    const s = this.data.sessions[index];
    if (!s || s.sessionStatus !== 'DRAFT') return;
    const coachIdx = Math.max(0, this.data.coaches.findIndex((c) => c.id === s.coachId));
    const venueIdx = Math.max(0, this.data.venues.findIndex((v) => v.id === s.venueId));
    const tplIdx = Math.max(0, this.data.templates.findIndex((t) => t.id === s.courseTemplateId));

    this.setData({
      showSessionPopup: true,
      editingSessionId: s.id,
      sessionForm: {
        templateIndex: tplIdx,
        title: s.title || '',
        coachIndex: coachIdx,
        venueIndex: venueIdx,
        date: extractDateStr(s.startTime) || getOffsetDateStr(1),
        startHM: extractTimeHM(s.startTime),
        endHM: extractTimeHM(s.endTime),
        capacity: String(s.capacity || 10),
        publishImmediately: false
      }
    });
  },

  closeSessionPopup() {
    this.setData({ showSessionPopup: false });
  },

  onSessionPickerChange(e) {
    const { field } = e.currentTarget.dataset;
    const idx = Number(e.detail.value) || 0;
    const patch = { [`sessionForm.${field}`]: idx };
    if (field === 'templateIndex' && !this.data.editingSessionId && this.data.templates[idx]) {
      patch['sessionForm.title'] = this.data.templates[idx].name;
    }
    this.setData(patch);
  },

  onSessionInput(e) {
    const { field } = e.currentTarget.dataset;
    this.setData({ [`sessionForm.${field}`]: e.detail.value });
  },

  onSessionDateOrTimeChange(e) {
    const { field } = e.currentTarget.dataset;
    this.setData({ [`sessionForm.${field}`]: e.detail.value });
  },

  onTogglePublishImmediately(e) {
    this.setData({ 'sessionForm.publishImmediately': Boolean(e.detail) });
  },

  handleSaveSession() {
    const { editingSessionId, sessionForm, templates, coaches, venues, savingSession } = this.data;
    if (savingSession) return;
    const tpl = templates[sessionForm.templateIndex];
    const coach = coaches[sessionForm.coachIndex];
    const venue = venues[sessionForm.venueIndex];
    if (!coach || !venue || (!editingSessionId && !tpl)) {
      wx.showToast({ title: '请完整选择课程模板、教练和场地', icon: 'none' });
      return;
    }

    const startTime = toIsoLocalDateTime(sessionForm.date, sessionForm.startHM);
    const endTime = toIsoLocalDateTime(sessionForm.date, sessionForm.endHM);
    const capacity = Math.max(1, Number(sessionForm.capacity) || 10);

    this.setData({ savingSession: true });
    let req;
    if (editingSessionId) {
      req = api.admin.updateDraftClassSession(editingSessionId, {
        title: (sessionForm.title || '').trim() || undefined,
        coachId: coach.id,
        venueId: venue.id,
        startTime,
        endTime,
        capacity
      });
    } else {
      req = api.admin.createClassSession({
        courseTemplateId: tpl.id,
        title: (sessionForm.title || '').trim() || undefined,
        coachId: coach.id,
        venueId: venue.id,
        startTime,
        endTime,
        capacity,
        publishImmediately: sessionForm.publishImmediately
      });
    }

    req
      .then(() => {
        this.setData({ showSessionPopup: false });
        wx.showToast({
          title: editingSessionId ? '草稿已更新' : (sessionForm.publishImmediately ? '团课已校验并发布' : '团课草稿已保存'),
          icon: 'success'
        });
        this.loadSessions();
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '保存团课场次失败', icon: 'none', duration: 2800 });
      })
      .finally(() => {
        this.setData({ savingSession: false });
      });
  },

  handlePublishSession(e) {
    const { id, title } = e.currentTarget.dataset;
    wx.showModal({
      title: '冲突校验并发布团课',
      content: `发布“${title}”后将立即校验并占用授课教练与场地资源，对会员开放报名。确认发布吗？`,
      success: (modalRes) => {
        if (!modalRes.confirm) return;
        api.admin
          .publishClassSession(id)
          .then(() => {
            wx.showToast({ title: '团课发布成功', icon: 'success' });
            this.loadSessions();
          })
          .catch((err) => {
            wx.showToast({ title: (err && err.message) || '发布校验未通过', icon: 'none', duration: 2800 });
          });
      }
    });
  },

  openCancelSessionPopup(e) {
    const { index } = e.currentTarget.dataset;
    const s = this.data.sessions[index];
    if (!s) return;
    const defaultItem = this.data.cancelReasons.length
      ? this.data.cancelReasons[this.data.cancelReasons.length - 1]
      : null;
    this.setData({
      showCancelPopup: true,
      cancellingSession: s,
      cancelReasonCode: defaultItem ? defaultItem.itemCode : '',
      cancelReasonText: defaultItem ? defaultItem.itemLabel : ''
    });
  },

  closeCancelPopup() {
    this.setData({ showCancelPopup: false });
  },

  onSelectCancelCode(e) {
    const { code } = e.currentTarget.dataset;
    const prevLabel = this.data.cancelReasonCode
      ? dictService.getDictLabel('cancel_reason_type', this.data.cancelReasonCode, '')
      : '';
    const nextLabel = dictService.getDictLabel('cancel_reason_type', code, '');
    const currentText = (this.data.cancelReasonText || '').trim();
    const patch = { cancelReasonCode: code };
    if (!currentText || currentText === prevLabel) {
      patch.cancelReasonText = nextLabel;
    }
    this.setData(patch);
  },

  onCancelReasonInput(e) {
    this.setData({ cancelReasonText: e.detail.value || '' });
  },

  handleConfirmCancelSession() {
    const { cancellingSession, cancelReasonCode, cancelReasonText, cancelling } = this.data;
    if (!cancellingSession || cancelling) return;
    const fallbackLabel = cancelReasonCode
      ? dictService.getDictLabel('cancel_reason_type', cancelReasonCode, '')
      : '';
    const reason = (cancelReasonText || '').trim() || fallbackLabel;
    if (!reason) {
      wx.showToast({ title: '整场取消必须填写具体取消原因', icon: 'none' });
      return;
    }

    this.setData({ cancelling: true });
    api.admin
      .cancelClassSession(cancellingSession.id, {
        reasonCode: cancelReasonCode || undefined,
        reason
      })
      .then((res) => {
        const d = (res && res.data) || {};
        this.setData({ showCancelPopup: false });
        wx.showModal({
          title: '整场取消完成',
          content: `已释放资源占用 ${d.releasedOccupancies || 0} 条，联动取消有效会员报名 ${d.cancelledReservations || 0} 条，并写入审计日志。`,
          showCancel: false
        });
        this.loadSessions();
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '整场取消失败', icon: 'none', duration: 2500 });
      })
      .finally(() => {
        this.setData({ cancelling: false });
      });
  },

  // ==================== 课程模板新建 / 编辑 ====================

  openCreateTemplate() {
    const defaultCat = this.data.courseCategories.length ? this.data.courseCategories[0].itemCode : '';
    this.setData({
      showTemplatePopup: true,
      editingTemplateId: null,
      templateForm: {
        name: '',
        categoryCode: defaultCat,
        durationMinutes: '60',
        description: '',
        status: 'ENABLED'
      }
    });
  },

  openEditTemplate(e) {
    const { index } = e.currentTarget.dataset;
    const t = this.data.templates[index];
    if (!t) return;
    this.setData({
      showTemplatePopup: true,
      editingTemplateId: t.id,
      templateForm: {
        name: t.name || '',
        categoryCode: t.categoryCode || '',
        durationMinutes: String(t.durationMinutes || 60),
        description: t.description || '',
        status: t.status || 'ENABLED'
      }
    });
  },

  closeTemplatePopup() {
    this.setData({ showTemplatePopup: false });
  },

  onTemplateInput(e) {
    const { field } = e.currentTarget.dataset;
    this.setData({ [`templateForm.${field}`]: e.detail.value });
  },

  onSelectTemplateCat(e) {
    this.setData({ 'templateForm.categoryCode': e.currentTarget.dataset.code });
  },

  onSelectTemplateStatus(e) {
    this.setData({ 'templateForm.status': e.currentTarget.dataset.code });
  },

  handleSaveTemplate() {
    const { editingTemplateId, templateForm, savingTemplate } = this.data;
    if (savingTemplate) return;
    if (!templateForm.name || !templateForm.name.trim()) {
      wx.showToast({ title: '请输入课程模板名称', icon: 'none' });
      return;
    }
    if (!templateForm.categoryCode) {
      wx.showToast({ title: '请选择课程分类', icon: 'none' });
      return;
    }

    const payload = {
      name: templateForm.name.trim(),
      categoryCode: templateForm.categoryCode,
      durationMinutes: Math.max(15, Number(templateForm.durationMinutes) || 60),
      description: (templateForm.description || '').trim(),
      status: templateForm.status
    };

    this.setData({ savingTemplate: true });
    const req = editingTemplateId
      ? api.admin.updateCourseTemplate(editingTemplateId, payload)
      : api.admin.createCourseTemplate(payload);
    req
      .then(() => {
        this.setData({ showTemplatePopup: false });
        wx.showToast({ title: editingTemplateId ? '课程模板已更新' : '课程模板已新增', icon: 'success' });
        this.loadTemplates();
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '保存模板失败', icon: 'none' });
      })
      .finally(() => {
        this.setData({ savingTemplate: false });
      });
  }
});
