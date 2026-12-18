const dictService = require('../../services/dict');

const STYLE_MAP = {
  primary: { bg: '#eff6ff', fg: '#1d4ed8', border: '#bfdbfe' },
  success: { bg: '#ecfdf5', fg: '#047857', border: '#a7f3d0' },
  warning: { bg: '#fffbeb', fg: '#b45309', border: '#fde68a' },
  danger: { bg: '#fef2f2', fg: '#b91c1c', border: '#fecaca' },
  default: { bg: '#f1f5f9', fg: '#475569', border: '#e2e8f0' }
};

Component({
  properties: {
    dictCode: {
      type: String,
      value: ''
    },
    code: {
      type: String,
      value: ''
    },
    size: {
      type: String,
      value: 'medium'
    },
    plain: {
      type: Boolean,
      value: false
    },
    fallback: {
      type: String,
      value: ''
    },
    dictVersion: {
      type: Number,
      value: 0
    }
  },

  data: {
    label: '--',
    tagStyle: 'default',
    bgColor: '#f1f5f9',
    textColor: '#475569'
  },

  observers: {
    'dictCode, code, fallback, dictVersion'() {
      this.syncDictDisplay();
    }
  },

  lifetimes: {
    attached() {
      this.syncDictDisplay();
      dictService
        .loadDicts()
        .then(() => {
          this.syncDictDisplay();
        })
        .catch(() => {});
    }
  },

  methods: {
    syncDictDisplay() {
      const { dictCode, code, fallback } = this.data;
      if (!code) {
        this.setData({
          label: fallback || '--',
          tagStyle: 'default',
          bgColor: STYLE_MAP.default.bg,
          textColor: STYLE_MAP.default.fg
        });
        return;
      }
      const label = dictService.getDictLabel(dictCode, code, fallback || code);
      const tagStyle = dictService.getDictTagStyle(dictCode, code);
      const palette = STYLE_MAP[tagStyle] || STYLE_MAP.default;
      this.setData({
        label,
        tagStyle,
        bgColor: palette.bg,
        textColor: palette.fg
      });
    }
  }
});
