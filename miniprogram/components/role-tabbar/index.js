const TAB_CONFIG = {
  MEMBER: [
    { key: 'home', label: '首页', icon: 'wap-home-o', url: '/pages/member/home' },
    { key: 'reservations', label: '我的预约', icon: 'orders-o', url: '/pages/member/my-reservations' },
    { key: 'profile', label: '我的', icon: 'user-o', url: '/pages/common/profile' }
  ],
  COACH: [
    { key: 'schedule', label: '课表', icon: 'calendar-o', url: '/pages/coach/schedule' },
    { key: 'history', label: '历史授课', icon: 'notes-o', url: '/pages/coach/history' },
    { key: 'profile', label: '我的', icon: 'user-o', url: '/pages/common/profile' }
  ],
  ADMIN: [
    { key: 'dashboard', label: '工作台', icon: 'apps-o', url: '/pages/admin/dashboard' },
    { key: 'class', label: '排班课程', icon: 'todo-list-o', url: '/pages/admin/class-manage' },
    { key: 'reservation', label: '预约记录', icon: 'records', url: '/pages/admin/reservation-manage' },
    { key: 'system', label: '系统', icon: 'setting-o', url: '/pages/admin/dict-manage' }
  ]
};

Component({
  properties: {
    role: {
      type: String,
      value: 'MEMBER'
    },
    active: {
      type: String,
      value: ''
    }
  },

  data: {
    tabs: TAB_CONFIG.MEMBER
  },

  observers: {
    role(newRole) {
      const key = String(newRole || 'MEMBER').toUpperCase();
      this.setData({
        tabs: TAB_CONFIG[key] || TAB_CONFIG.MEMBER
      });
    }
  },

  lifetimes: {
    attached() {
      const key = String(this.data.role || 'MEMBER').toUpperCase();
      this.setData({
        tabs: TAB_CONFIG[key] || TAB_CONFIG.MEMBER
      });
    }
  },

  methods: {
    onTapItem(e) {
      const { key, url } = e.currentTarget.dataset;
      if (!url || key === this.data.active) {
        return;
      }
      wx.reLaunch({ url });
    }
  }
});
