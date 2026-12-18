const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { getOffsetDateStr, formatDateTime } = require('../../utils/time');

Page({
  data: {
    loading: true,
    loadingMore: false,
    error: '',
    keyword: '',
    statusDicts: [],
    managedStatusOptions: [],
    selectedStatus: '',
    items: [],
    page: 1,
    size: 15,
    total: 0,
    hasMore: false,
    showFormPopup: false,
    editingId: null,
    form: {
      memberNo: '',
      name: '',
      gender: '男',
      phone: '',
      status: 'ACTIVE',
      validUntil: '',
      remark: ''
    },
    saving: false
  },

  onLoad() {
    this.initPage();
  },

  onPullDownRefresh() {
    this.loadMembers(true).finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  onReachBottom() {
    if (this.data.hasMore && !this.data.loadingMore && !this.data.loading) {
      this.loadMembers(false);
    }
  },

  initPage() {
    authService
      .ensurePageAuth('ADMIN')
      .then(() => dictService.loadDicts())
      .then(() => {
        const statusDicts = dictService.getDictItems('member_status');
        // EXPIRED 由系统按有效期自动判定，管理员仅维护 ACTIVE/FROZEN/DISABLED
        const managedStatusOptions = statusDicts.filter((item) => item.itemCode !== 'EXPIRED');
        this.setData({ statusDicts, managedStatusOptions });
        return this.loadMembers(true);
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({ loading: false, error: (err && err.message) || '加载会员档案失败' });
      });
  },

  loadMembers(reset = true) {
    const nextPage = reset ? 1 : this.data.page + 1;
    this.setData(reset ? { loading: true, error: '' } : { loadingMore: true });

    return api.admin
      .listMembers({
        keyword: this.data.keyword || undefined,
        status: this.data.selectedStatus || undefined,
        page: nextPage,
        size: this.data.size
      })
      .then((res) => {
        const data = (res && res.data) || {};
        const fetched = data.items || [];
        const merged = reset ? fetched : this.data.items.concat(fetched);
        const total = Number(data.total) || 0;
        this.setData({
          items: merged,
          page: nextPage,
          total,
          hasMore: merged.length < total,
          loading: false,
          loadingMore: false
        });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          loadingMore: false,
          error: reset ? ((err && err.message) || '查询会员列表失败') : ''
        });
      });
  },

  onSearchChange(e) {
    this.setData({ keyword: e.detail || '' });
  },

  onSearchConfirm() {
    this.loadMembers(true);
  },

  onSearchClear() {
    this.setData({ keyword: '' });
    this.loadMembers(true);
  },

  onSelectStatusFilter(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedStatus) return;
    this.setData({ selectedStatus: code });
    this.loadMembers(true);
  },

  openCreatePopup() {
    this.setData({
      showFormPopup: true,
      editingId: null,
      form: {
        memberNo: '',
        name: '',
        gender: '男',
        phone: '',
        status: 'ACTIVE',
        validUntil: getOffsetDateStr(180),
        remark: ''
      }
    });
  },

  openEditPopup(e) {
    const { index } = e.currentTarget.dataset;
    const item = this.data.items[index];
    if (!item) return;
    this.setData({
      showFormPopup: true,
      editingId: item.id,
      form: {
        memberNo: item.memberNo || '',
        name: item.name || '',
        gender: item.gender || '男',
        phone: item.phone || '',
        status: item.managedStatus || 'ACTIVE',
        validUntil: item.validUntil || getOffsetDateStr(180),
        remark: item.remark || ''
      }
    });
  },

  closeFormPopup() {
    this.setData({ showFormPopup: false });
  },

  onFormInput(e) {
    const { field } = e.currentTarget.dataset;
    this.setData({ [`form.${field}`]: e.detail.value });
  },

  onSelectFormGender(e) {
    this.setData({ 'form.gender': e.currentTarget.dataset.val });
  },

  onSelectFormStatus(e) {
    this.setData({ 'form.status': e.currentTarget.dataset.code });
  },

  onValidUntilChange(e) {
    this.setData({ 'form.validUntil': e.detail.value });
  },

  handleSaveMember() {
    const { editingId, form, saving } = this.data;
    if (saving) return;
    if (!form.name || !form.name.trim()) {
      wx.showToast({ title: '请输入会员姓名', icon: 'none' });
      return;
    }
    if (!form.validUntil) {
      wx.showToast({ title: '请选择有效期截止日', icon: 'none' });
      return;
    }

    const payload = {
      name: form.name.trim(),
      gender: form.gender,
      phone: (form.phone || '').trim() || undefined,
      status: form.status,
      validUntil: form.validUntil,
      remark: (form.remark || '').trim()
    };
    if (!editingId && form.memberNo && form.memberNo.trim()) {
      payload.memberNo = form.memberNo.trim();
    }

    this.setData({ saving: true });
    const req = editingId ? api.admin.updateMember(editingId, payload) : api.admin.createMember(payload);
    req
      .then(() => {
        this.setData({ showFormPopup: false });
        wx.showToast({ title: editingId ? '会员档案已更新' : '会员档案已新建', icon: 'success' });
        this.loadMembers(true);
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '保存会员档案失败', icon: 'none', duration: 2500 });
      })
      .finally(() => {
        this.setData({ saving: false });
      });
  },

  handleGenerateBindingCode(e) {
    const { id, name } = e.currentTarget.dataset;
    if (!id) return;
    api.admin
      .createMemberBindingCode(id, 72)
      .then((res) => {
        const data = (res && res.data) || {};
        wx.showModal({
          title: `已生成绑定码（${name}）`,
          content: `一次性绑定码：${data.code}\n有效期至：${formatDateTime(data.expiresAt)}\n旧未使用码已自动作废。`,
          confirmText: '复制绑定码',
          success(modalRes) {
            if (modalRes.confirm && data.code) {
              wx.setClipboardData({ data: data.code });
            }
          }
        });
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '生成绑定码失败', icon: 'none' });
      });
  }
});
