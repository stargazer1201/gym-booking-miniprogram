Component({
  properties: {
    loading: {
      type: Boolean,
      value: false
    },
    error: {
      type: String,
      value: ''
    },
    empty: {
      type: Boolean,
      value: false
    },
    emptyText: {
      type: String,
      value: '暂无相关数据'
    },
    loadingText: {
      type: String,
      value: '正在加载...'
    }
  },

  methods: {
    onRetry() {
      this.triggerEvent('retry');
    }
  }
});
