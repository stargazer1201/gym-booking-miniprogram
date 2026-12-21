const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { buildDateStrip, extractTimeHM, getOffsetDateStr } = require('../../utils/time');

Page({
  data: {
    loading: true,
    error: '',
    venueTypes: [],
    selectedVenueType: '',
    dateList: [],
    selectedDate: '',
    venues: [],
    selectedSlotKey: '',
    selectedBooking: null
  },

  onLoad() {
    this._initialized = false;
    this.initPage();
  },

  onShow() {
    if (this._initialized) {
      this.loadVenuesAndSlots();
    }
  },

  onPullDownRefresh() {
    this.loadVenuesAndSlots().finally(() => {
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
        const venueTypes = dictService.getDictItems('venue_type');
        // 默认选中明天（演示数据默认开放未来3天），用户可自由切换到今天或其他日期
        const defaultDate = dateList.length > 1 ? dateList[1].date : getOffsetDateStr(0);
        this.setData({
          venueTypes,
          dateList,
          selectedDate: defaultDate
        });
        this._initialized = true;
        return this.loadVenuesAndSlots();
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载场地列表失败'
        });
      });
  },

  loadVenuesAndSlots() {
    const { selectedVenueType, selectedDate } = this.data;
    this.setData({ loading: true, error: '', selectedSlotKey: '', selectedBooking: null });

    return api.catalog
      .listVenues(selectedVenueType || undefined)
      .then((res) => {
        const venueList = (res && res.data) || [];
        if (!venueList.length) {
          this.setData({ venues: [], loading: false });
          return;
        }
        return Promise.all(
          venueList.map((v) =>
            api.catalog
              .getVenueSlots(v.id, selectedDate)
              .then((slotRes) => {
                const rawSlots = (slotRes && slotRes.data && slotRes.data.slots) || [];
                const slots = rawSlots.map((s) => ({
                  key: `${v.id}_${s.startTime}_${s.endTime}`,
                  startTime: s.startTime,
                  endTime: s.endTime,
                  timeLabel: `${extractTimeHM(s.startTime)}-${extractTimeHM(s.endTime)}`,
                  available: Boolean(s.available),
                  occupied: Boolean(s.occupied),
                  unavailableReason: s.unavailableReason || ''
                }));
                return Object.assign({}, v, { slots });
              })
              .catch(() => Object.assign({}, v, { slots: [] }))
          )
        ).then((enriched) => {
          this.setData({ venues: enriched, loading: false });
        });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          error: (err && err.message) || '查询场地可约时段失败'
        });
      });
  },

  onSelectVenueType(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedVenueType) return;
    this.setData({ selectedVenueType: code });
    this.loadVenuesAndSlots();
  },

  onSelectDate(e) {
    const { date } = e.currentTarget.dataset;
    if (!date || date === this.data.selectedDate) return;
    this.setData({ selectedDate: date });
    this.loadVenuesAndSlots();
  },

  onSelectSlot(e) {
    const { venueIndex, slotIndex } = e.currentTarget.dataset;
    const venue = this.data.venues[venueIndex];
    const slot = venue && venue.slots[slotIndex];
    if (!venue || !slot) return;
    if (!slot.available) {
      wx.showToast({ title: slot.unavailableReason || '该时段暂不可约', icon: 'none' });
      return;
    }

    this.setData({
      selectedSlotKey: slot.key,
      selectedBooking: {
        reservationType: 'VENUE_BOOKING',
        venueId: venue.id,
        venueName: venue.name,
        venueType: venue.venueType,
        title: `${venue.name} 自主训练`,
        startTime: slot.startTime,
        endTime: slot.endTime,
        timeLabel: slot.timeLabel,
        slotDate: this.data.selectedDate,
        capacity: venue.capacity || 1
      }
    });
  },

  goBookingConfirm() {
    if (!this.data.selectedBooking) {
      wx.showToast({ title: '请先选择一个可约时段', icon: 'none' });
      return;
    }
    wx.setStorageSync('pending_booking_draft', this.data.selectedBooking);
    wx.navigateTo({ url: '/pages/member/booking-confirm' });
  }
});
