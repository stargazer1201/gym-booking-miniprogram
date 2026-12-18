const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { getOffsetDateStr, formatDateAndRange, formatDateTime, toIsoLocalDateTime } = require('../../utils/time');

Page({
  data: {
    loading: true,
    error: '',
    keyword: '',
    statusDicts: [],
    selectedStatus: '',
    coaches: [],
    venues: [],
    venuePickerOptions: ['不指定独立场地'],
    // 教练档案弹窗
    showCoachPopup: false,
    editingCoachId: null,
    coachForm: {
      coachNo: '',
      name: '',
      phone: '',
      specialty: '',
      bio: '',
      status: 'ENABLED'
    },
    savingCoach: false,
    // 教练可用时段弹窗
    showSlotPopup: false,
    activeCoach: null,
    slotsLoading: false,
    coachSlots: [],
    slotDate: '',
    slotStartHM: '14:00',
    slotEndHM: '18:00',
    slotVenueIndex: 0,
    savingSlot: false
  },

  onLoad() {
    this.initPage();
  },

  onPullDownRefresh() {
    this.loadCoaches().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  initPage() {
    authService
      .ensurePageAuth('ADMIN')
      .then(() =>
        Promise.all([
          dictService.loadDicts(),
          api.admin.listVenues({ status: 'ENABLED' }).catch(() => ({ data: [] }))
        ])
      )
      .then(([, venuesRes]) => {
        const venues = (venuesRes && venuesRes.data) || [];
        const venuePickerOptions = ['不指定独立场地'].concat(venues.map((v) => v.name));
        this.setData({
          statusDicts: dictService.getDictItems('resource_status'),
          venues,
          venuePickerOptions,
          slotDate: getOffsetDateStr(1)
        });
        return this.loadCoaches();
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({ loading: false, error: (err && err.message) || '加载教练管理失败' });
      });
  },

  loadCoaches() {
    this.setData({ loading: true, error: '' });
    return api.admin
      .listCoaches({
        keyword: this.data.keyword || undefined,
        status: this.data.selectedStatus || undefined
      })
      .then((res) => {
        this.setData({ coaches: (res && res.data) || [], loading: false });
      })
      .catch((err) => {
        this.setData({ loading: false, error: (err && err.message) || '查询教练列表失败' });
      });
  },

  onSearchChange(e) {
    this.setData({ keyword: e.detail || '' });
  },

  onSearchConfirm() {
    this.loadCoaches();
  },

  onSearchClear() {
    this.setData({ keyword: '' });
    this.loadCoaches();
  },

  onSelectStatusFilter(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedStatus) return;
    this.setData({ selectedStatus: code });
    this.loadCoaches();
  },

  openCreateCoach() {
    this.setData({
      showCoachPopup: true,
      editingCoachId: null,
      coachForm: { coachNo: '', name: '', phone: '', specialty: '', bio: '', status: 'ENABLED' }
    });
  },

  openEditCoach(e) {
    const { index } = e.currentTarget.dataset;
    const c = this.data.coaches[index];
    if (!c) return;
    this.setData({
      showCoachPopup: true,
      editingCoachId: c.id,
      coachForm: {
        coachNo: c.coachNo || '',
        name: c.name || '',
        phone: c.phone || '',
        specialty: c.specialty || '',
        bio: c.bio || '',
        status: c.status || 'ENABLED'
      }
    });
  },

  closeCoachPopup() {
    this.setData({ showCoachPopup: false });
  },

  onCoachInput(e) {
    const { field } = e.currentTarget.dataset;
    this.setData({ [`coachForm.${field}`]: e.detail.value });
  },

  onSelectCoachStatus(e) {
    this.setData({ 'coachForm.status': e.currentTarget.dataset.code });
  },

  handleSaveCoach() {
    const { editingCoachId, coachForm, savingCoach } = this.data;
    if (savingCoach) return;
    if (!coachForm.name || !coachForm.name.trim()) {
      wx.showToast({ title: '请输入教练姓名', icon: 'none' });
      return;
    }

    const payload = {
      name: coachForm.name.trim(),
      phone: (coachForm.phone || '').trim() || undefined,
      specialty: (coachForm.specialty || '').trim(),
      bio: (coachForm.bio || '').trim(),
      status: coachForm.status
    };
    if (!editingCoachId && coachForm.coachNo && coachForm.coachNo.trim()) {
      payload.coachNo = coachForm.coachNo.trim();
    }

    this.setData({ savingCoach: true });
    const req = editingCoachId ? api.admin.updateCoach(editingCoachId, payload) : api.admin.createCoach(payload);
    req
      .then(() => {
        this.setData({ showCoachPopup: false });
        wx.showToast({ title: editingCoachId ? '教练资料已更新' : '教练档案已新增', icon: 'success' });
        this.loadCoaches();
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '保存教练失败', icon: 'none' });
      })
      .finally(() => {
        this.setData({ savingCoach: false });
      });
  },

  handleGenerateCoachBindCode(e) {
    const { id, name } = e.currentTarget.dataset;
    api.admin
      .createCoachBindingCode(id, 72)
      .then((res) => {
        const data = (res && res.data) || {};
        wx.showModal({
          title: `教练绑定码（${name}）`,
          content: `一次性绑定码：${data.code}\n有效期至：${formatDateTime(data.expiresAt)}`,
          confirmText: '复制绑定码',
          success(modalRes) {
            if (modalRes.confirm && data.code) {
              wx.setClipboardData({ data: data.code });
            }
          }
        });
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '生成绑定码失败', icon: 'none' });
      });
  },

  openSlotPopup(e) {
    const { index } = e.currentTarget.dataset;
    const coach = this.data.coaches[index];
    if (!coach) return;
    this.setData({
      showSlotPopup: true,
      activeCoach: coach,
      slotVenueIndex: 0
    });
    this.loadCoachSlots(coach.id);
  },

  closeSlotPopup() {
    this.setData({ showSlotPopup: false });
  },

  loadCoachSlots(coachId) {
    this.setData({ slotsLoading: true });
    api.admin
      .listCoachSlots({ coachId })
      .then((res) => {
        const list = ((res && res.data) || []).map((s) =>
          Object.assign({}, s, { timeRangeText: formatDateAndRange(s.startTime, s.endTime) })
        );
        this.setData({ coachSlots: list, slotsLoading: false });
      })
      .catch(() => {
        this.setData({ coachSlots: [], slotsLoading: false });
      });
  },

  onSlotDateChange(e) {
    this.setData({ slotDate: e.detail.value });
  },

  onSlotStartChange(e) {
    this.setData({ slotStartHM: e.detail.value });
  },

  onSlotEndChange(e) {
    this.setData({ slotEndHM: e.detail.value });
  },

  onSlotVenueChange(e) {
    this.setData({ slotVenueIndex: Number(e.detail.value) || 0 });
  },

  handleAddCoachSlot() {
    const { activeCoach, slotDate, slotStartHM, slotEndHM, slotVenueIndex, venues, savingSlot } = this.data;
    if (!activeCoach || savingSlot) return;
    if (!slotDate || !slotStartHM || !slotEndHM) {
      wx.showToast({ title: '请完整选择日期与起止时间', icon: 'none' });
      return;
    }
    const chosenVenue = slotVenueIndex > 0 ? venues[slotVenueIndex - 1] : null;
    this.setData({ savingSlot: true });
    api.admin
      .createCoachSlot({
        coachId: activeCoach.id,
        startTime: toIsoLocalDateTime(slotDate, slotStartHM),
        endTime: toIsoLocalDateTime(slotDate, slotEndHM),
        venueId: chosenVenue ? chosenVenue.id : undefined
      })
      .then(() => {
        wx.showToast({ title: '排班时段已新增', icon: 'success' });
        this.loadCoachSlots(activeCoach.id);
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '新增排班时段失败', icon: 'none', duration: 2500 });
      })
      .finally(() => {
        this.setData({ savingSlot: false });
      });
  },

  handleToggleSlotStatus(e) {
    const { id, status } = e.currentTarget.dataset;
    const nextStatus = status === 'ENABLED' ? 'DISABLED' : 'ENABLED';
    api.admin
      .updateCoachSlotStatus(id, nextStatus)
      .then(() => {
        wx.showToast({ title: '排班状态已更新', icon: 'success' });
        if (this.data.activeCoach) {
          this.loadCoachSlots(this.data.activeCoach.id);
        }
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '更新失败', icon: 'none' });
      });
  }
});
