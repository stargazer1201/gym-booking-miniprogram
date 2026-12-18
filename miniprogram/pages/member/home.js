const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange } = require('../../utils/time');

Page({
  data: {
    loading: true,
    error: '',
    user: null,
    memberProfile: null,
    rules: null,
    upcomingList: [],
    isMemberActive: true,
    inactiveHint: ''
  },

  onShow() {
    this.loadHome();
  },

  onPullDownRefresh() {
    this.loadHome().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  loadHome() {
    this.setData({ loading: true, error: '' });
    return authService
      .ensurePageAuth('MEMBER')
      .then((user) =>
        Promise.all([
          dictService.loadDicts().catch(() => ({})),
          api.config.getBookingRules().catch(() => ({ data: {} })),
          api.reservation.listMine({ tab: 'UPCOMING', page: 1, size: 3 }).catch(() => ({ data: { items: [] } }))
        ]).then(([, rulesRes, resListRes]) => {
          const mp = user.memberProfile || null;
          const eff = mp ? mp.effectiveStatus : 'DISABLED';
          const isMemberActive = eff === 'ACTIVE';
          let inactiveHint = '';
          if (eff === 'FROZEN') {
            inactiveHint = '您的会员资格当前已冻结，暂不可新建预约；已有未来预约不会被自动删除。';
          } else if (eff === 'EXPIRED') {
            inactiveHint = `您的会员资格已于 ${mp.validUntil} 到期，暂不可新建预约；请联系门店管理员续期。`;
          } else if (eff !== 'ACTIVE') {
            inactiveHint = '您的会员资格当前处于停用状态，暂不可新建预约；请联系门店管理员处理。';
          }

          const rawItems = (resListRes && resListRes.data && resListRes.data.items) || [];
          const upcomingList = rawItems.map((item) =>
            Object.assign({}, item, {
              timeRangeText: formatDateAndRange(item.startTime, item.endTime)
            })
          );

          const rules = (rulesRes && rulesRes.data) || {};
          const app = getApp();
          if (app && app.globalData) {
            app.globalData.bookingRules = rules;
          }

          this.setData({
            loading: false,
            user,
            memberProfile: mp,
            rules,
            upcomingList,
            isMemberActive,
            inactiveHint
          });
        })
      )
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载会员首页失败'
        });
      });
  },

  goVenueList() {
    wx.navigateTo({ url: '/pages/member/venue-list' });
  },

  goCoachList() {
    wx.navigateTo({ url: '/pages/member/coach-list' });
  },

  goClassList() {
    wx.navigateTo({ url: '/pages/member/class-list' });
  },

  goMyReservations() {
    wx.reLaunch({ url: '/pages/member/my-reservations' });
  },

  goTrainingRecords() {
    wx.navigateTo({ url: '/pages/member/training-records' });
  },

  goReservationDetail(e) {
    const { id } = e.currentTarget.dataset;
    if (!id) return;
    wx.navigateTo({ url: `/pages/member/reservation-detail?id=${id}` });
  }
});
