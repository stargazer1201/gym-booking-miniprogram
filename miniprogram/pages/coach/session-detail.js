const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange, formatDateTime } = require('../../utils/time');

Page({
  data: {
    sessionId: null,
    loading: true,
    error: '',
    session: null,
    members: []
  },

  onLoad(options) {
    const id = options && options.id ? Number(options.id) : null;
    if (!id) {
      this.setData({ loading: false, error: '缺少授课场次 ID' });
      return;
    }
    this.setData({ sessionId: id });
  },

  onShow() {
    if (this.data.sessionId) {
      this.loadDetail();
    }
  },

  onPullDownRefresh() {
    this.loadDetail().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  loadDetail() {
    this.setData({ loading: true, error: '' });
    return authService
      .ensurePageAuth('COACH')
      .then(() =>
        Promise.all([
          dictService.loadDicts().catch(() => ({})),
          api.coach.getSessionMembers(this.data.sessionId)
        ])
      )
      .then(([, res]) => {
        const data = (res && res.data) || {};
        const session = data.session || null;
        if (session) {
          session.timeRangeText = formatDateAndRange(session.startTime, session.endTime);
          session.teachingRecordedText = session.teachingRecordedAt ? formatDateTime(session.teachingRecordedAt) : '';
        }
        const members = (data.members || []).map((m) =>
          Object.assign({}, m, {
            attendanceUpdatedText: m.attendanceUpdatedAt ? formatDateTime(m.attendanceUpdatedAt) : ''
          })
        );
        this.setData({ session, members, loading: false });
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载授课详情失败'
        });
      });
  },

  goAttendancePage() {
    if (!this.data.sessionId) return;
    wx.navigateTo({ url: `/pages/coach/attendance-complete?id=${this.data.sessionId}` });
  }
});
