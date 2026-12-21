const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');

const TAG_STYLES = [
  { code: 'primary', label: '蓝色 primary' },
  { code: 'success', label: '绿色 success' },
  { code: 'warning', label: '橙色 warning' },
  { code: 'danger', label: '红色 danger' },
  { code: 'default', label: '灰色 default' }
];

Page({
  data: {
    activeCategory: 'BUSINESS_CATEGORY', // 'BUSINESS_CATEGORY' | 'SYSTEM_STATUS'
    loading: true,
    itemsLoading: false,
    error: '',
    allTypes: [],
    filteredTypes: [],
    selectedDictCode: '',
    selectedTypeInfo: null,
    items: [],
    tagStyles: TAG_STYLES,
    resourceStatusDicts: [],
    // 弹窗
    showItemPopup: false,
    editingItem: null,
    itemForm: {
      itemCode: '',
      itemLabel: '',
      tagStyle: 'primary',
      sortOrder: '10',
      status: 'ENABLED',
      remark: ''
    },
    saving: false
  },

  onShow() {
    this.initPage();
  },

  onPullDownRefresh() {
    this.initPage().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  initPage() {
    this.setData({ loading: true, error: '' });
    return authService
      .ensurePageAuth('ADMIN')
      .then(() => Promise.all([dictService.loadDicts(true), api.admin.listDictTypes()]))
      .then(([, typesRes]) => {
        const allTypes = (typesRes && typesRes.data) || [];
        const resourceStatusDicts = dictService.getDictItems('resource_status');
        this.setData({ allTypes, resourceStatusDicts, loading: false });
        this.applyCategoryFilter(this.data.activeCategory, this.data.selectedDictCode);
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({ loading: false, error: (err && err.message) || '加载数据字典失败' });
      });
  },

  applyCategoryFilter(category, preferCode) {
    const filteredTypes = this.data.allTypes.filter((t) => t.category === category);
    let chosen = filteredTypes.find((t) => t.dictCode === preferCode) || filteredTypes[0] || null;
    this.setData({
      activeCategory: category,
      filteredTypes,
      selectedDictCode: chosen ? chosen.dictCode : '',
      selectedTypeInfo: chosen
    });
    if (chosen) {
      this.loadItems(chosen.dictCode);
    } else {
      this.setData({ items: [] });
    }
  },

  loadItems(dictCode) {
    this.setData({ itemsLoading: true });
    api.admin
      .listDictItems(dictCode)
      .then((res) => {
        const list = ((res && res.data) || []).map((item) => {
          const palette = dictService.getTagPalette(item.tagStyle);
          return Object.assign({}, item, {
            previewBg: palette.bg,
            previewFg: palette.fg
          });
        });
        this.setData({ items: list, itemsLoading: false });
      })
      .catch((err) => {
        this.setData({ itemsLoading: false });
        wx.showToast({ title: (err && err.message) || '加载字典项失败', icon: 'none' });
      });
  },

  onSwitchCategory(e) {
    const { cat } = e.currentTarget.dataset;
    if (!cat || cat === this.data.activeCategory) return;
    this.applyCategoryFilter(cat, '');
  },

  onSelectDictType(e) {
    const { code } = e.currentTarget.dataset;
    if (!code || code === this.data.selectedDictCode) return;
    const info = this.data.filteredTypes.find((t) => t.dictCode === code) || null;
    this.setData({ selectedDictCode: code, selectedTypeInfo: info });
    this.loadItems(code);
  },

  openCreateItem() {
    if (!this.data.selectedTypeInfo || this.data.selectedTypeInfo.category !== 'BUSINESS_CATEGORY') {
      wx.showToast({ title: '系统内置状态字典不允许新增状态编码', icon: 'none' });
      return;
    }
    this.setData({
      showItemPopup: true,
      editingItem: null,
      itemForm: {
        itemCode: '',
        itemLabel: '',
        tagStyle: 'primary',
        sortOrder: String((this.data.items.length + 1) * 10),
        status: 'ENABLED',
        remark: ''
      }
    });
  },

  openEditItem(e) {
    const item = this.data.items[e.currentTarget.dataset.index];
    if (!item) return;
    this.setData({
      showItemPopup: true,
      editingItem: item,
      itemForm: {
        itemCode: item.itemCode || '',
        itemLabel: item.itemLabel || '',
        tagStyle: item.tagStyle || 'default',
        sortOrder: String(item.sortOrder != null ? item.sortOrder : 10),
        status: item.status || 'ENABLED',
        remark: item.remark || ''
      }
    });
  },

  closeItemPopup() {
    this.setData({ showItemPopup: false });
  },

  onItemInput(e) {
    const { field } = e.currentTarget.dataset;
    let val = e.detail.value || '';
    if (field === 'itemCode') {
      val = val.toUpperCase();
    }
    this.setData({ [`itemForm.${field}`]: val });
  },

  onSelectTagStyle(e) {
    this.setData({ 'itemForm.tagStyle': e.currentTarget.dataset.code });
  },

  onSelectItemStatus(e) {
    this.setData({ 'itemForm.status': e.currentTarget.dataset.code });
  },

  handleSaveItem() {
    const { editingItem, itemForm, selectedDictCode, saving } = this.data;
    if (saving) return;
    if (!itemForm.itemLabel.trim()) {
      wx.showToast({ title: '请输入字典项中文名称', icon: 'none' });
      return;
    }
    if (!editingItem && !itemForm.itemCode.trim()) {
      wx.showToast({ title: '请输入字典项编码（大写字母/数字/下划线）', icon: 'none' });
      return;
    }

    this.setData({ saving: true });
    let req;
    if (editingItem) {
      const payload = {
        itemLabel: itemForm.itemLabel.trim(),
        tagStyle: itemForm.tagStyle,
        sortOrder: Number(itemForm.sortOrder) || 10,
        remark: (itemForm.remark || '').trim()
      };
      if (!editingItem.isSystem) {
        payload.status = itemForm.status;
      }
      req = api.admin.updateDictItem(editingItem.id, payload);
    } else {
      req = api.admin.createDictItem(selectedDictCode, {
        itemCode: itemForm.itemCode.trim().toUpperCase(),
        itemLabel: itemForm.itemLabel.trim(),
        tagStyle: itemForm.tagStyle,
        sortOrder: Number(itemForm.sortOrder) || 10,
        remark: (itemForm.remark || '').trim()
      });
    }

    req
      .then(() => dictService.refreshDicts().catch(() => ({})))
      .then(() => {
        this.setData({ showItemPopup: false });
        wx.showToast({ title: editingItem ? '字典项已更新并同步' : '字典项已新增并同步', icon: 'success' });
        this.loadItems(selectedDictCode);
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '保存字典项失败', icon: 'none', duration: 2600 });
      })
      .finally(() => {
        this.setData({ saving: false });
      });
  },

  handleDeleteItem(e) {
    const item = this.data.items[e.currentTarget.dataset.index];
    if (!item || item.isSystem) return;
    wx.showModal({
      title: '删除自定义字典项',
      content: `确认删除“${item.itemLabel}（${item.itemCode}）”吗？若已被业务数据引用，请改为停用。`,
      confirmColor: '#dc2626',
      success: (modalRes) => {
        if (!modalRes.confirm) return;
        api.admin
          .deleteDictItem(item.id)
          .then(() => dictService.refreshDicts().catch(() => ({})))
          .then(() => {
            wx.showToast({ title: '已删除并刷新字典缓存', icon: 'success' });
            this.loadItems(this.data.selectedDictCode);
          })
          .catch((err) => {
            wx.showToast({ title: (err && err.message) || '删除失败', icon: 'none', duration: 2600 });
          });
      }
    });
  },

  goSettingsAudit() {
    wx.navigateTo({ url: '/pages/admin/settings-audit' });
  }
});
