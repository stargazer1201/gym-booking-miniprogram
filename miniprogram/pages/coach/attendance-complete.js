const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange } = require('../../utils/time');

Page({
  data: {
    sessionId: null,
    loading: true,
    error: '',
    session: null,
    members: [],
    attendedLabel: '已到课',
    absentLabel: '缺席',
    summary: '',
    markingId: null,
    completing: false,
    windowTip: '',
    windowNoticeType: 'info'
  },

  onLoad(options) {
    const id = options && options.id ? Number(options.id) : null;
    if (!id) {
      this.setData({ loading: false, error: '缺少授课场次 ID' });
      return;
    }
    this.setData({ sessionId: id });
    this.loadData();
  },

  onPullDownRefresh() {
    this.loadData().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  loadData() {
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
        let windowTip = '';
        let windowNoticeType = 'info';

        if (session) {
          session.timeRangeText = formatDateAndRange(session.startTime, session.endTime);
          if (session.teachingStatus === 'COMPLETED') {
            windowTip = '本场次已完成授课登记；若需异常更正请联系门店管理员留痕处理。';
            windowNoticeType = 'success';
          } else if (session.canCompleteTeaching) {
            windowTip = '课程时间已结束：您可继续核对逐名到课结果，并提交“确认授课完成”。';
            windowNoticeType = 'success';
          } else if (session.canRecordAttendance) {
            windowTip = '课程进行中：已解锁逐名到课登记；课程结束后将解锁“确认授课完成”。';
            windowNoticeType = 'info';
          } else {
            windowTip = '课程尚未开始：服务端规定开课后方可登记到课，课程结束后方可登记授课完成。';
            windowNoticeType = 'warn';
          }
        }

        const attendedLabel = dictService.getDictLabel('attendance_status', 'ATTENDED', 'ATTENDED');
        const absentLabel = dictService.getDictLabel('attendance_status', 'ABSENT', 'ABSENT');

        this.setData({
          session,
          members: data.members || [],
          summary: (session && session.teachingSummary) || this.data.summary || '',
          attendedLabel,
          absentLabel,
          windowTip,
          windowNoticeType,
          loading: false
        });
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载登记数据失败'
        });
      });
  },

  handleMarkAttendance(e) {
    const { reservationId, status } = e.currentTarget.dataset;
    if (!reservationId || !status || this.data.markingId) {
      return;
    }

    this.setData({ markingId: reservationId });
    api.coach
      .markAttendance(reservationId, status)
      .then(() => {
        wx.showToast({
          title: `已登记：${dictService.getDictLabel('attendance_status', status, status)}`,
          icon: 'success'
        });
        this.loadData();
      })
      .catch((err) => {
        wx.showToast({
          title: (err && err.message) || '到课登记失败',
          icon: 'none',
          duration: 2500
        });
      })
      .finally(() => {
        this.setData({ markingId: null });
      });
  },

  onSummaryInput(e) {
    this.setData({ summary: e.detail.value || '' });
  },

  handleCompleteTeaching() {
    const { session, summary, completing } = this.data;
    if (!session || completing) return;
    if (session.teachingStatus === 'COMPLETED') {
      wx.showToast({ title: '本场次已完成授课登记', icon: 'none' });
      return;
    }

    wx.showModal({
      title: '确认授课完成',
      content: '提交后该场次授课状态将标记为“已完成”，且不可重复提交。确认继续吗？',
      success: (modalRes) => {
        if (!modalRes.confirm) return;
        this.setData({ completing: true });
        api.coach
          .completeTeaching(session.id, (summary || '').trim())
          .then(() => {
            wx.showToast({ title: '授课完成登记成功', icon: 'success' });
            this.loadData();
          })
          .catch((err) => {
            wx.showToast({
              title: (err && err.message) || '提交授课完成失败',
              icon: 'none',
              duration: 2600
            });
          })
          .finally(() => {
            this.setData({ completing: false });
          });
      }
    });
  },

  goHistory() {
    wx.reLaunch({ url: '/pages/coach/history' });
  }
});
