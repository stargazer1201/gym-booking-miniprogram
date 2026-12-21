const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { buildDateStrip, extractTimeHM, getOffsetDateStr } = require('../../utils/time');

Page({
  data: {
    loading: true,
    error: '',
    keyword: '',
    dateList: [],
    selectedDate: '',
    coaches: [],
    selectedSlotKey: '',
    selectedBooking: null
  },

  onLoad() {
    this._initialized = false;
    this.initPage();
  },

  onShow() {
    if (this._initialized) {
      this.loadCoachesAndSlots();
    }
  },

  onPullDownRefresh() {
    this.loadCoachesAndSlots().finally(() => {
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
        const dateList = buildDateStrip(maxDays + 1);
        const defaultDate = dateList.length > 1 ? dateList[1].date : getOffsetDateStr(0);
        this.setData({ dateList, selectedDate: defaultDate });
        this._initialized = true;
        return this.loadCoachesAndSlots();
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载教练列表失败'
        });
      });
  },

  loadCoachesAndSlots() {
    const { keyword, selectedDate } = this.data;
    this.setData({ loading: true, error: '', selectedSlotKey: '', selectedBooking: null });

    return api.catalog
      .listCoaches(keyword || undefined)
      .then((res) => {
        const list = (res && res.data) || [];
        if (!list.length) {
          this.setData({ coaches: [], loading: false });
          return;
        }
        return Promise.all(
          list.map((c) =>
            api.catalog
              .getCoachSlots(c.id, selectedDate)
              .then((slotRes) => {
                const rawSlots = (slotRes && slotRes.data && slotRes.data.slots) || [];
                const slots = rawSlots.map((s) => ({
                  key: `${c.id}_${s.startTime}_${s.endTime}`,
                  startTime: s.startTime,
                  endTime: s.endTime,
                  timeLabel: `${extractTimeHM(s.startTime)}-${extractTimeHM(s.endTime)}`,
                  venueId: s.venueId || null,
                  venueName: s.venueName || '',
                  available: Boolean(s.available),
                  occupied: Boolean(s.occupied),
                  unavailableReason: s.unavailableReason || ''
                }));
                return Object.assign({}, c, {
                  avatarChar: (c.name || '教').slice(0, 1),
                  slots
                });
              })
              .catch(() =>
                Object.assign({}, c, {
                  avatarChar: (c.name || '教').slice(0, 1),
                  slots: []
                })
              )
          )
        ).then((enriched) => {
          this.setData({ coaches: enriched, loading: false });
        });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          error: (err && err.message) || '查询教练可约时段失败'
        });
      });
  },

  onSearchChange(e) {
    this.setData({ keyword: e.detail || '' });
  },

  onSearchConfirm() {
    this.loadCoachesAndSlots();
  },

  onSearchClear() {
    this.setData({ keyword: '' });
    this.loadCoachesAndSlots();
  },

  onSelectDate(e) {
    const { date } = e.currentTarget.dataset;
    if (!date || date === this.data.selectedDate) return;
    this.setData({ selectedDate: date });
    this.loadCoachesAndSlots();
  },

  onSelectSlot(e) {
    const { coachIndex, slotIndex } = e.currentTarget.dataset;
    const coach = this.data.coaches[coachIndex];
    const slot = coach && coach.slots[slotIndex];
    if (!coach || !slot) return;
    if (!slot.available) {
      wx.showToast({ title: slot.unavailableReason || '该时段已被占用或不可约', icon: 'none' });
      return;
    }

    this.setData({
      selectedSlotKey: slot.key,
      selectedBooking: {
        reservationType: 'PRIVATE_TRAINING',
        coachId: coach.id,
        coachName: coach.name,
        venueId: slot.venueId || null,
        venueName: slot.venueName || '默认不指定独立房间',
        title: `${coach.name} 私教一对一`,
        startTime: slot.startTime,
        endTime: slot.endTime,
        timeLabel: slot.timeLabel,
        slotDate: this.data.selectedDate,
        capacity: 1
      }
    });
  },

  goBookingConfirm() {
    if (!this.data.selectedBooking) {
      wx.showToast({ title: '请先选择教练可约时段', icon: 'none' });
      return;
    }
    wx.setStorageSync('pending_booking_draft', this.data.selectedBooking);
    wx.navigateTo({ url: '/pages/member/booking-confirm' });
  }
});
