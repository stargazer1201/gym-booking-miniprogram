const dictService = require('../../services/dict');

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
      this._onDictUpdated = () => {
        this.syncDictDisplay();
      };
      dictService.subscribe(this._onDictUpdated);
      this.syncDictDisplay();
      dictService
        .loadDicts()
        .then(() => {
          this.syncDictDisplay();
        })
        .catch(() => {});
    },
    detached() {
      if (this._onDictUpdated) {
        dictService.unsubscribe(this._onDictUpdated);
        this._onDictUpdated = null;
      }
    }
  },

  methods: {
    syncDictDisplay() {
      const { dictCode, code, fallback } = this.data;
      if (!code) {
        const defPalette = dictService.getTagPalette('default');
        this.setData({
          label: fallback || '--',
          tagStyle: 'default',
          bgColor: defPalette.bg,
          textColor: defPalette.fg
        });
        return;
      }
      const label = dictService.getDictLabel(dictCode, code, fallback || code);
      const tagStyle = dictService.getDictTagStyle(dictCode, code);
      const palette = dictService.getTagPalette(tagStyle);
      this.setData({
        label,
        tagStyle,
        bgColor: palette.bg,
        textColor: palette.fg
      });
    }
  }
});
