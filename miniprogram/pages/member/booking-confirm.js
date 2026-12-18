const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange, formatDateTime, generateIdempotencyKey } = require('../../utils/time');

Page({
  data: {
    draft: null,
    timeRangeText: '',
    cancelRuleText: '',
    idempotencyKey: '',
    memberRemark: '',
    submitting: false,
    errorMessage: ''
  },

  onLoad() {
    const draft = wx.getStorageSync('pending_booking_draft') || null;
    if (!draft || !draft.reservationType) {
      wx.showToast({ title: '缺少待确认的预约信息', icon: 'none' });
      setTimeout(() => {
        wx.navigateBack({ fail: () => wx.reLaunch({ url: '/pages/member/home' }) });
      }, 600);
      return;
    }

    const idempotencyKey = generateIdempotencyKey('res');
    const timeRangeText = formatDateAndRange(draft.startTime, draft.endTime);

    this.setData({
      draft,
      timeRangeText,
      idempotencyKey
    });

    authService.ensurePageAuth('MEMBER').catch(() => {});
    dictService.loadDicts().catch(() => {});
    api.config
      .getBookingRules()
      .then((res) => {
        const rules = (res && res.data) || {};
        const cancelMin = rules.cancelCutoffMinutes != null ? rules.cancelCutoffMinutes : 120;
        const stopMin = rules.bookingCutoffMinutes != null ? rules.bookingCutoffMinutes : 30;
        let cancelRuleText = `开课/开始前 ${cancelMin} 分钟可自助取消；距开始不足 ${stopMin} 分钟停止报名`;
        if (draft.cancelDeadline) {
          cancelRuleText = `${formatDateTime(draft.cancelDeadline)} 前可自助取消（提前 ${cancelMin} 分钟）`;
        }
        this.setData({ cancelRuleText });
      })
      .catch(() => {
        this.setData({ cancelRuleText: '开课/开始前按门店规则截止时间可自助取消' });
      });
  },

  onRemarkInput(e) {
    this.setData({ memberRemark: e.detail.value || '' });
  },

  handleSubmit() {
    const { draft, idempotencyKey, memberRemark, submitting } = this.data;
    if (submitting || !draft) {
      return;
    }

    const payload = {
      reservationType: draft.reservationType,
      idempotencyKey,
      memberRemark: (memberRemark || '').trim() || undefined
    };

    if (draft.reservationType === 'GROUP_CLASS') {
      payload.sessionId = draft.sessionId;
    } else if (draft.reservationType === 'PRIVATE_TRAINING') {
      payload.coachId = draft.coachId;
      if (draft.venueId) {
        payload.venueId = draft.venueId;
      }
      payload.startTime = draft.startTime;
      payload.endTime = draft.endTime;
    } else if (draft.reservationType === 'VENUE_BOOKING') {
      payload.venueId = draft.venueId;
      payload.startTime = draft.startTime;
      payload.endTime = draft.endTime;
    }

    this.setData({ submitting: true, errorMessage: '' });

    api.reservation
      .create(payload)
      .then((res) => {
        const detail = res && res.data;
        wx.removeStorageSync('pending_booking_draft');
        wx.showToast({
          title: detail && detail.idempotentReplay ? '已命中幂等防重，返回原预约' : '预约提交成功',
          icon: 'success',
          duration: 1500
        });
        setTimeout(() => {
          if (detail && detail.id) {
            wx.redirectTo({ url: `/pages/member/reservation-detail?id=${detail.id}` });
          } else {
            wx.reLaunch({ url: '/pages/member/my-reservations' });
          }
        }, 700);
      })
      .catch((err) => {
        this.setData({
          errorMessage: (err && err.message) || '提交预约失败，请核对时段冲突或资格状态'
        });
      })
      .finally(() => {
        this.setData({ submitting: false });
      });
  }
});
