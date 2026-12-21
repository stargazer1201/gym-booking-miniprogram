const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange } = require('../../utils/time');

Page({
  data: {
    activeTab: 'reservations', // 'reservations' | 'teaching'
    loading: true,
    loadingMore: false,
    error: '',
    reservationTypes: [],
    reservationStatuses: [],
    attendanceStatuses: [],
    teachingStatuses: [],
    cancelReasons: [],
    // 筛选条件
    keyword: '',
    filterDate: '',
    selectedResType: '',
    selectedResStatus: '',
    selectedTeachingStatus: '',
    // 数据与分页
    items: [],
    page: 1,
    size: 15,
    total: 0,
    hasMore: false,
    // 受控取消弹窗
    showCancelPopup: false,
    targetRes: null,
    cancelReasonCode: '',
    cancelReason: '',
    submitting: false,
    // 更正到课弹窗
    showAttPopup: false,
    attTargetStatus: 'ATTENDED',
    attReason: '',
    // 更正授课弹窗
    showTeachPopup: false,
    targetSession: null,
    teachTargetStatus: 'COMPLETED',
    teachSummary: '',
    teachReason: ''
  },

  onShow() {
    this.initPage();
  },

  onPullDownRefresh() {
    this.loadList(true).finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  onReachBottom() {
    if (this.data.hasMore && !this.data.loadingMore && !this.data.loading) {
      this.loadList(false);
    }
  },

  initPage() {
    authService
      .ensurePageAuth('ADMIN')
      .then(() => dictService.loadDicts())
      .then(() => {
        this.setData({
          reservationTypes: dictService.getDictItems('reservation_type'),
          reservationStatuses: dictService.getDictItems('reservation_status'),
          attendanceStatuses: dictService.getDictItems('attendance_status'),
          teachingStatuses: dictService.getDictItems('teaching_status'),
          cancelReasons: dictService.getDictItems('cancel_reason_type')
        });
        return this.loadList(true);
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({ loading: false, error: (err && err.message) || '加载门店预约与授课记录失败' });
      });
  },

  loadList(reset = true) {
    const nextPage = reset ? 1 : this.data.page + 1;
    this.setData(reset ? { loading: true, error: '' } : { loadingMore: true });

    let req;
    if (this.data.activeTab === 'reservations') {
      req = api.admin.listReservations({
        date: this.data.filterDate || undefined,
        reservationType: this.data.selectedResType || undefined,
        status: this.data.selectedResStatus || undefined,
        keyword: this.data.keyword || undefined,
        page: nextPage,
        size: this.data.size
      });
    } else {
      req = api.admin.listTeachingRecords({
        date: this.data.filterDate || undefined,
        teachingStatus: this.data.selectedTeachingStatus || undefined,
        page: nextPage,
        size: this.data.size
      });
    }

    return req
      .then((res) => {
        const data = (res && res.data) || {};
        const fetched = (data.items || []).map((item) =>
          Object.assign({}, item, {
            timeRangeText: formatDateAndRange(item.startTime, item.endTime)
          })
        );
        const merged = reset ? fetched : this.data.items.concat(fetched);
        const total = Number(data.total) || 0;
        this.setData({
          items: merged,
          page: nextPage,
          total,
          hasMore: merged.length < total,
          loading: false,
          loadingMore: false
        });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          loadingMore: false,
          error: reset ? ((err && err.message) || '查询记录失败') : ''
        });
      });
  },

  onSwitchTab(e) {
    const { tab } = e.currentTarget.dataset;
    if (!tab || tab === this.data.activeTab) return;
    this.setData({ activeTab: tab, items: [] });
    this.loadList(true);
  },

  onSearchChange(e) {
    this.setData({ keyword: e.detail || '' });
  },

  onSearchConfirm() {
    this.loadList(true);
  },

  onSearchClear() {
    this.setData({ keyword: '' });
    this.loadList(true);
  },

  onFilterDateChange(e) {
    this.setData({ filterDate: e.detail.value });
    this.loadList(true);
  },

  clearFilterDate() {
    this.setData({ filterDate: '' });
    this.loadList(true);
  },

  onSelectResType(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedResType) return;
    this.setData({ selectedResType: code });
    this.loadList(true);
  },

  onSelectResStatus(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedResStatus) return;
    this.setData({ selectedResStatus: code });
    this.loadList(true);
  },

  onSelectTeachingStatus(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedTeachingStatus) return;
    this.setData({ selectedTeachingStatus: code });
    this.loadList(true);
  },

  // ==================== 受控取消单条预约 ====================

  openCancelPopup(e) {
    const item = this.data.items[e.currentTarget.dataset.index];
    if (!item) return;
    const defaultItem = this.data.cancelReasons.length ? this.data.cancelReasons[0] : null;
    this.setData({
      showCancelPopup: true,
      targetRes: item,
      cancelReasonCode: defaultItem ? defaultItem.itemCode : '',
      cancelReason: defaultItem ? defaultItem.itemLabel : ''
    });
  },

  closeCancelPopup() {
    this.setData({ showCancelPopup: false });
  },

  onSelectCancelCode(e) {
    const code = e.currentTarget.dataset.code;
    const prevLabel = this.data.cancelReasonCode
      ? dictService.getDictLabel('cancel_reason_type', this.data.cancelReasonCode, '')
      : '';
    const nextLabel = dictService.getDictLabel('cancel_reason_type', code, '');
    const currentText = (this.data.cancelReason || '').trim();
    const patch = { cancelReasonCode: code };
    if (!currentText || currentText === prevLabel) {
      patch.cancelReason = nextLabel;
    }
    this.setData(patch);
  },

  onCancelReasonInput(e) {
    this.setData({ cancelReason: e.detail.value || '' });
  },

  handleConfirmAdminCancel() {
    const { targetRes, cancelReasonCode, cancelReason, submitting } = this.data;
    if (!targetRes || submitting) return;
    const fallbackLabel = cancelReasonCode
      ? dictService.getDictLabel('cancel_reason_type', cancelReasonCode, '')
      : '';
    const finalReason = (cancelReason || '').trim() || fallbackLabel;
    if (!finalReason) {
      wx.showToast({ title: '受控取消必须填写操作原因', icon: 'none' });
      return;
    }

    this.setData({ submitting: true });
    api.admin
      .cancelReservation(targetRes.id, {
        reasonCode: cancelReasonCode || undefined,
        reason: finalReason
      })
      .then(() => {
        this.setData({ showCancelPopup: false });
        wx.showToast({ title: '已受控取消并留痕', icon: 'success' });
        this.loadList(true);
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '取消失败', icon: 'none', duration: 2500 });
      })
      .finally(() => {
        this.setData({ submitting: false });
      });
  },

  // ==================== 异常更正到课状态 ====================

  openAttPopup(e) {
    const item = this.data.items[e.currentTarget.dataset.index];
    if (!item) return;
    this.setData({
      showAttPopup: true,
      targetRes: item,
      attTargetStatus: item.attendanceStatus || 'ATTENDED',
      attReason: ''
    });
  },

  closeAttPopup() {
    this.setData({ showAttPopup: false });
  },

  onSelectAttStatus(e) {
    this.setData({ attTargetStatus: e.currentTarget.dataset.code });
  },

  onAttReasonInput(e) {
    this.setData({ attReason: e.detail.value || '' });
  },

  handleConfirmCorrectAttendance() {
    const { targetRes, attTargetStatus, attReason, submitting } = this.data;
    if (!targetRes || submitting) return;
    if (!attReason.trim()) {
      wx.showToast({ title: '异常更正必须填写更正原因', icon: 'none' });
      return;
    }

    this.setData({ submitting: true });
    api.admin
      .correctAttendance(targetRes.id, {
        attendanceStatus: attTargetStatus,
        reason: attReason.trim()
      })
      .then(() => {
        this.setData({ showAttPopup: false });
        wx.showToast({ title: '到课状态已更正并留痕', icon: 'success' });
        this.loadList(true);
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '更正失败', icon: 'none', duration: 2500 });
      })
      .finally(() => {
        this.setData({ submitting: false });
      });
  },

  // ==================== 异常更正授课记录 ====================

  openTeachPopup(e) {
    const item = this.data.items[e.currentTarget.dataset.index];
    if (!item) return;
    this.setData({
      showTeachPopup: true,
      targetSession: item,
      teachTargetStatus: item.teachingStatus || 'COMPLETED',
      teachSummary: item.teachingSummary || '',
      teachReason: ''
    });
  },

  closeTeachPopup() {
    this.setData({ showTeachPopup: false });
  },

  onSelectTeachStatus(e) {
    this.setData({ teachTargetStatus: e.currentTarget.dataset.code });
  },

  onTeachSummaryInput(e) {
    this.setData({ teachSummary: e.detail.value || '' });
  },

  onTeachReasonInput(e) {
    this.setData({ teachReason: e.detail.value || '' });
  },

  handleConfirmCorrectTeaching() {
    const { targetSession, teachTargetStatus, teachSummary, teachReason, submitting } = this.data;
    if (!targetSession || submitting) return;
    if (!teachReason.trim()) {
      wx.showToast({ title: '更正授课记录必须填写原因', icon: 'none' });
      return;
    }

    this.setData({ submitting: true });
    api.admin
      .correctTeaching(targetSession.sessionId, {
        teachingStatus: teachTargetStatus,
        summary: teachSummary.trim(),
        reason: teachReason.trim()
      })
      .then(() => {
        this.setData({ showTeachPopup: false });
        wx.showToast({ title: '授课记录已更正并留痕', icon: 'success' });
        this.loadList(true);
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '更正授课失败', icon: 'none', duration: 2500 });
      })
      .finally(() => {
        this.setData({ submitting: false });
      });
  },

  goAuditLogs() {
    wx.navigateTo({ url: '/pages/admin/settings-audit?tab=audit' });
  }
});
