const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { getOffsetDateStr, formatDateTime } = require('../../utils/time');

const QUICK_ENTRIES = [
  { key: 'member', name: '会员管理', icon: 'friends-o', url: '/pages/admin/member-manage', mode: 'navigate' },
  { key: 'coach', name: '教练排班', icon: 'manager-o', url: '/pages/admin/coach-manage', mode: 'navigate' },
  { key: 'venue', name: '场地管理', icon: 'hotel-o', url: '/pages/admin/venue-manage', mode: 'navigate' },
  { key: 'class', name: '团课管理', icon: 'fire-o', url: '/pages/admin/class-manage', mode: 'relaunch' },
  { key: 'res', name: '预约/授课', icon: 'records', url: '/pages/admin/reservation-manage', mode: 'relaunch' },
  { key: 'dict', name: '数据字典', icon: 'bookmark-o', url: '/pages/admin/dict-manage', mode: 'relaunch', highlight: true },
  { key: 'rules', name: '预约规则', icon: 'setting-o', url: '/pages/admin/settings-audit?tab=config', mode: 'navigate' },
  { key: 'audit', name: '操作日志', icon: 'shield-o', url: '/pages/admin/settings-audit?tab=audit', mode: 'navigate' },
  { key: 'profile', name: '个人中心', icon: 'user-o', url: '/pages/common/profile', mode: 'navigate' }
];

Page({
  data: {
    loading: true,
    error: '',
    today: '',
    entries: QUICK_ENTRIES,
    stats: {
      todaySessions: 0,
      todayActiveReservations: 0,
      pendingTeaching: 0,
      expiredMembers: 0,
      fullSessions: 0
    },
    recentLogs: []
  },

  onShow() {
    this.loadDashboard();
  },

  onPullDownRefresh() {
    this.loadDashboard().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  loadDashboard() {
    const today = getOffsetDateStr(0);
    this.setData({ loading: true, error: '', today });

    return authService
      .ensurePageAuth('ADMIN')
      .then(() =>
        Promise.all([
          dictService.loadDicts().catch(() => ({})),
          api.admin.listClassSessions({ sessionDate: today }).catch(() => ({ data: [] })),
          api.admin.listReservations({ date: today, status: 'ACTIVE', page: 1, size: 1 }).catch(() => ({ data: { total: 0 } })),
          api.admin.listTeachingRecords({ teachingStatus: 'PENDING', page: 1, size: 1 }).catch(() => ({ data: { total: 0 } })),
          api.admin.listMembers({ status: 'EXPIRED', page: 1, size: 1 }).catch(() => ({ data: { total: 0 } })),
          api.admin.listAuditLogs({ page: 1, size: 3 }).catch(() => ({ data: { items: [] } }))
        ])
      )
      .then(([, sessionsRes, resRes, teachRes, expiredRes, logsRes]) => {
        const sessions = (sessionsRes && sessionsRes.data) || [];
        const published = sessions.filter((s) => s.sessionStatus === 'PUBLISHED');
        const fullSessions = published.filter((s) => Number(s.remainingSeats) === 0).length;
        const rawLogs = (logsRes && logsRes.data && logsRes.data.items) || [];
        const recentLogs = rawLogs.map((log) =>
          Object.assign({}, log, {
            createdAtText: formatDateTime(log.createdAt)
          })
        );

        this.setData({
          loading: false,
          stats: {
            todaySessions: published.length,
            todayActiveReservations: (resRes && resRes.data && resRes.data.total) || 0,
            pendingTeaching: (teachRes && teachRes.data && teachRes.data.total) || 0,
            expiredMembers: (expiredRes && expiredRes.data && expiredRes.data.total) || 0,
            fullSessions
          },
          recentLogs
        });
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载管理工作台失败'
        });
      });
  },

  onTapEntry(e) {
    const { url, mode } = e.currentTarget.dataset;
    if (!url) return;
    if (mode === 'relaunch') {
      wx.reLaunch({ url });
    } else {
      wx.navigateTo({ url });
    }
  },

  goAuditLogs() {
    wx.navigateTo({ url: '/pages/admin/settings-audit?tab=audit' });
  }
});
