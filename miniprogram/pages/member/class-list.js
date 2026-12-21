const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { buildDateStrip, formatDateAndRange, formatDateTime } = require('../../utils/time');

Page({
  data: {
    loading: true,
    error: '',
    categories: [],
    selectedCategory: '',
    dateList: [],
    selectedDate: '',
    sessions: [],
    showDetailPopup: false,
    detailLoading: false,
    detailSession: null
  },

  onLoad() {
    this._initialized = false;
    this.initPage();
  },

  onShow() {
    if (this._initialized) {
      this.loadSessions();
    }
  },

  onPullDownRefresh() {
    this.loadSessions().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  initPage() {
    this.setData({ loading: true, error: '' });
    authService
      .ensurePageAuth('MEMBER')
      .then(() =>
        Promise.all([
          dictService.loadDicts(),
          api.config.getBookingRules().catch(() => ({ data: { maxAdvanceDays: 7 } }))
        ])
      )
      .then(([, rulesRes]) => {
        const maxDays = (rulesRes && rulesRes.data && rulesRes.data.maxAdvanceDays) || 7;
        const dateList = [{ date: '', label: '全部', shortDate: '近期' }].concat(buildDateStrip(maxDays + 1));
        const categories = dictService.getDictItems('course_category');
        this.setData({ categories, dateList, selectedDate: '' });
        this._initialized = true;
        return this.loadSessions();
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载团课列表失败'
        });
      });
  },

  loadSessions() {
    const { selectedDate, selectedCategory } = this.data;
    this.setData({ loading: true, error: '' });

    return api.catalog
      .listClassSessions({
        date: selectedDate || undefined,
        categoryCode: selectedCategory || undefined
      })
      .then((res) => {
        const raw = (res && res.data) || [];
        const sessions = raw.map((item) => {
          const cap = Math.max(1, Number(item.capacity) || 1);
          const booked = Number(item.bookedCount) || 0;
          const percent = Math.min(100, Math.round((booked / cap) * 100));
          return Object.assign({}, item, {
            timeRangeText: formatDateAndRange(item.startTime, item.endTime),
            percent
          });
        });
        this.setData({ sessions, loading: false });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          error: (err && err.message) || '加载已发布团课失败'
        });
      });
  },

  onSelectCategory(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedCategory) return;
    this.setData({ selectedCategory: code });
    this.loadSessions();
  },

  onSelectDate(e) {
    const { date } = e.currentTarget.dataset;
    if (date === this.data.selectedDate) return;
    this.setData({ selectedDate: date });
    this.loadSessions();
  },

  openSessionDetail(e) {
    const { id } = e.currentTarget.dataset;
    if (!id) return;
    this.setData({ showDetailPopup: true, detailLoading: true, detailSession: null });

    api.catalog
      .getClassSessionDetail(id)
      .then((res) => {
        const detail = (res && res.data) || null;
        if (detail) {
          detail.timeRangeText = formatDateAndRange(detail.startTime, detail.endTime);
          detail.cancelDeadlineText = formatDateTime(detail.cancelDeadline);
        }
        this.setData({ detailSession: detail, detailLoading: false });
      })
      .catch((err) => {
        this.setData({ detailLoading: false, showDetailPopup: false });
        wx.showToast({ title: (err && err.message) || '加载团课详情失败', icon: 'none' });
      });
  },

  closeDetailPopup() {
    this.setData({ showDetailPopup: false });
  },

  handleQuickBook(e) {
    const { index } = e.currentTarget.dataset;
    const item = this.data.sessions[index];
    if (!item) return;
    this.goConfirmWithSession(item);
  },

  handleConfirmFromDetail() {
    if (!this.data.detailSession) return;
    this.setData({ showDetailPopup: false });
    this.goConfirmWithSession(this.data.detailSession);
  },

  goConfirmWithSession(session) {
    if (!session.bookable) {
      wx.showToast({ title: session.unavailableReason || '当前不可报名该场次', icon: 'none' });
      return;
    }
    wx.setStorageSync('pending_booking_draft', {
      reservationType: 'GROUP_CLASS',
      sessionId: session.id,
      title: session.title,
      categoryCode: session.categoryCode,
      coachId: session.coachId,
      coachName: session.coachName,
      venueId: session.venueId,
      venueName: session.venueName,
      startTime: session.startTime,
      endTime: session.endTime,
      capacity: session.capacity,
      bookedCount: session.bookedCount,
      remainingSeats: session.remainingSeats,
      cancelDeadline: session.cancelDeadline || ''
    });
    wx.navigateTo({ url: '/pages/member/booking-confirm' });
  }
});
