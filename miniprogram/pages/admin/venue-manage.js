const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { getOffsetDateStr, formatDateAndRange, toIsoLocalDateTime } = require('../../utils/time');

Page({
  data: {
    loading: true,
    error: '',
    venueTypes: [],
    statusDicts: [],
    selectedType: '',
    selectedStatus: '',
    venues: [],
    // 场地弹窗
    showVenuePopup: false,
    editingVenueId: null,
    venueForm: {
      venueCode: '',
      name: '',
      venueType: '',
      description: '',
      capacity: '1',
      status: 'ENABLED'
    },
    savingVenue: false,
    // 开放时段弹窗
    showSlotPopup: false,
    activeVenue: null,
    slotsLoading: false,
    venueSlots: [],
    slotDate: '',
    slotStartHM: '09:00',
    slotEndHM: '21:00',
    savingSlot: false
  },

  onShow() {
    this.initPage();
  },

  onPullDownRefresh() {
    this.loadVenues().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  initPage() {
    authService
      .ensurePageAuth('ADMIN')
      .then(() => dictService.loadDicts(true))
      .then(() => {
        const venueTypes = dictService.getDictItems('venue_type');
        const statusDicts = dictService.getDictItems('resource_status');
        this.setData({
          venueTypes,
          statusDicts,
          slotDate: this.data.slotDate || getOffsetDateStr(1)
        });
        return this.loadVenues();
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({ loading: false, error: (err && err.message) || '加载场地管理失败' });
      });
  },

  loadVenues() {
    this.setData({ loading: true, error: '' });
    return api.admin
      .listVenues({
        venueType: this.data.selectedType || undefined,
        status: this.data.selectedStatus || undefined
      })
      .then((res) => {
        this.setData({ venues: (res && res.data) || [], loading: false });
      })
      .catch((err) => {
        this.setData({ loading: false, error: (err && err.message) || '查询场地列表失败' });
      });
  },

  onSelectTypeFilter(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedType) return;
    this.setData({ selectedType: code });
    this.loadVenues();
  },

  onSelectStatusFilter(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedStatus) return;
    this.setData({ selectedStatus: code });
    this.loadVenues();
  },

  goDictManage() {
    wx.reLaunch({ url: '/pages/admin/dict-manage' });
  },

  openCreateVenue() {
    const defaultType = this.data.venueTypes.length ? this.data.venueTypes[0].itemCode : '';
    this.setData({
      showVenuePopup: true,
      editingVenueId: null,
      venueForm: {
        venueCode: '',
        name: '',
        venueType: defaultType,
        description: '',
        capacity: '1',
        status: 'ENABLED'
      }
    });
  },

  openEditVenue(e) {
    const { index } = e.currentTarget.dataset;
    const v = this.data.venues[index];
    if (!v) return;
    this.setData({
      showVenuePopup: true,
      editingVenueId: v.id,
      venueForm: {
        venueCode: v.venueCode || '',
        name: v.name || '',
        venueType: v.venueType || '',
        description: v.description || '',
        capacity: String(v.capacity || 1),
        status: v.status || 'ENABLED'
      }
    });
  },

  closeVenuePopup() {
    this.setData({ showVenuePopup: false });
  },

  onVenueInput(e) {
    const { field } = e.currentTarget.dataset;
    this.setData({ [`venueForm.${field}`]: e.detail.value });
  },

  onSelectVenueType(e) {
    this.setData({ 'venueForm.venueType': e.currentTarget.dataset.code });
  },

  onSelectVenueStatus(e) {
    this.setData({ 'venueForm.status': e.currentTarget.dataset.code });
  },

  handleSaveVenue() {
    const { editingVenueId, venueForm, savingVenue } = this.data;
    if (savingVenue) return;
    if (!venueForm.name || !venueForm.name.trim()) {
      wx.showToast({ title: '请输入场地名称', icon: 'none' });
      return;
    }
    if (!venueForm.venueType) {
      wx.showToast({ title: '请选择场地类型', icon: 'none' });
      return;
    }

    const payload = {
      name: venueForm.name.trim(),
      venueType: venueForm.venueType,
      description: (venueForm.description || '').trim(),
      capacity: Math.max(1, Number(venueForm.capacity) || 1),
      status: venueForm.status
    };
    if (!editingVenueId && venueForm.venueCode && venueForm.venueCode.trim()) {
      payload.venueCode = venueForm.venueCode.trim();
    }

    this.setData({ savingVenue: true });
    const req = editingVenueId ? api.admin.updateVenue(editingVenueId, payload) : api.admin.createVenue(payload);
    req
      .then((res) => {
        this.setData({ showVenuePopup: false });
        const upcoming = res && res.data && res.data.activeUpcomingSessionCount;
        if (upcoming && upcoming > 0) {
          wx.showModal({
            title: '场地已停用（保留已有安排）',
            content: `该场地仍有 ${upcoming} 场未来有效安排，系统未静默删除，请前往预约/团课管理显式处理。`,
            showCancel: false
          });
        } else {
          wx.showToast({ title: editingVenueId ? '场地已更新' : '场地已新增', icon: 'success' });
        }
        this.loadVenues();
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '保存场地失败', icon: 'none', duration: 2500 });
      })
      .finally(() => {
        this.setData({ savingVenue: false });
      });
  },

  openSlotPopup(e) {
    const { index } = e.currentTarget.dataset;
    const venue = this.data.venues[index];
    if (!venue) return;
    this.setData({ showSlotPopup: true, activeVenue: venue });
    this.loadVenueSlots(venue.id);
  },

  closeSlotPopup() {
    this.setData({ showSlotPopup: false });
  },

  loadVenueSlots(venueId) {
    this.setData({ slotsLoading: true });
    api.admin
      .listVenueSlots({ venueId })
      .then((res) => {
        const list = ((res && res.data) || []).map((s) =>
          Object.assign({}, s, { timeRangeText: formatDateAndRange(s.startTime, s.endTime) })
        );
        this.setData({ venueSlots: list, slotsLoading: false });
      })
      .catch(() => {
        this.setData({ venueSlots: [], slotsLoading: false });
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

  handleAddVenueSlot() {
    const { activeVenue, slotDate, slotStartHM, slotEndHM, savingSlot } = this.data;
    if (!activeVenue || savingSlot) return;
    if (!slotDate || !slotStartHM || !slotEndHM) {
      wx.showToast({ title: '请完整选择日期与起止时间', icon: 'none' });
      return;
    }

    this.setData({ savingSlot: true });
    api.admin
      .createVenueSlot({
        venueId: activeVenue.id,
        startTime: toIsoLocalDateTime(slotDate, slotStartHM),
        endTime: toIsoLocalDateTime(slotDate, slotEndHM)
      })
      .then(() => {
        wx.showToast({ title: '开放时段已添加', icon: 'success' });
        this.loadVenueSlots(activeVenue.id);
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '添加开放时段失败', icon: 'none', duration: 2500 });
      })
      .finally(() => {
        this.setData({ savingSlot: false });
      });
  },

  handleToggleSlotStatus(e) {
    const { id, status } = e.currentTarget.dataset;
    const nextStatus = status === 'ENABLED' ? 'DISABLED' : 'ENABLED';
    api.admin
      .updateVenueSlotStatus(id, nextStatus)
      .then(() => {
        wx.showToast({ title: '时段状态已更新', icon: 'success' });
        if (this.data.activeVenue) {
          this.loadVenueSlots(this.data.activeVenue.id);
        }
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '更新失败', icon: 'none' });
      });
  }
});
