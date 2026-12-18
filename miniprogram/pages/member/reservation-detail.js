const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange, formatDateTime } = require('../../utils/time');

Page({
  data: {
    id: null,
    loading: true,
    error: '',
    detail: null,
    cancelReasons: [],
    selectedReasonCode: '',
    customReason: '',
    cancelling: false
  },

  onLoad(options) {
    const id = options && options.id ? Number(options.id) : null;
    if (!id) {
      this.setData({ loading: false, error: '缺少预约记录 ID' });
      return;
    }
    this.setData({ id });
    this.loadDetail();
  },

  onPullDownRefresh() {
    this.loadDetail().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  loadDetail() {
    this.setData({ loading: true, error: '' });
    return authService
      .ensurePageAuth('MEMBER')
      .then(() => Promise.all([dictService.loadDicts().catch(() => ({})), api.reservation.getMyDetail(this.data.id)]))
      .then(([, res]) => {
        const detail = (res && res.data) || null;
        if (detail) {
          detail.timeRangeText = formatDateAndRange(detail.startTime, detail.endTime);
          detail.cancelDeadlineText = formatDateTime(detail.cancelDeadline);
          detail.createdAtText = formatDateTime(detail.createdAt);
          detail.cancelledAtText = detail.cancelledAt ? formatDateTime(detail.cancelledAt) : '';
        }
        const cancelReasons = dictService.getDictItems('cancel_reason_type');
        const defaultCode = cancelReasons.length ? cancelReasons[0].itemCode : '';
        this.setData({
          detail,
          cancelReasons,
          selectedReasonCode: this.data.selectedReasonCode || defaultCode,
          loading: false
        });
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载预约详情失败'
        });
      });
  },

  onSelectReasonCode(e) {
    const { code } = e.currentTarget.dataset;
    this.setData({ selectedReasonCode: code === this.data.selectedReasonCode ? '' : code });
  },

  onCustomReasonInput(e) {
    this.setData({ customReason: e.detail.value || '' });
  },

  handleCancel() {
    const { detail, selectedReasonCode, customReason, cancelling } = this.data;
    if (!detail || !detail.cancellable || cancelling) {
      return;
    }

    const releaseTip =
      detail.reservationType === 'GROUP_CLASS'
        ? '取消团课报名将释放您占用的 1 个课程名额，不影响该场团课正常开设。'
        : '取消后将同步释放该时段的场地/教练资源占用。';

    wx.showModal({
      title: '确认取消预约',
      content: `${releaseTip}确认取消吗？`,
      confirmColor: '#dc2626',
      success: (modalRes) => {
        if (!modalRes.confirm) return;
        const label = selectedReasonCode ? dictService.getDictLabel('cancel_reason_type', selectedReasonCode, '') : '';
        const reason = (customReason || '').trim() || label || '会员自助取消';

        this.setData({ cancelling: true });
        api.reservation
          .cancelMine(detail.id, {
            reasonCode: selectedReasonCode || undefined,
            reason
          })
          .then((res) => {
            const already = res && res.data && res.data.alreadyCancelled;
            wx.showToast({
              title: already ? '该预约已处于取消状态' : '预约已取消',
              icon: 'success'
            });
            this.loadDetail();
          })
          .catch((err) => {
            wx.showToast({ title: (err && err.message) || '取消失败', icon: 'none', duration: 2500 });
          })
          .finally(() => {
            this.setData({ cancelling: false });
          });
      }
    });
  },

  goTrainingRecords() {
    wx.navigateTo({ url: '/pages/member/training-records' });
  }
});
