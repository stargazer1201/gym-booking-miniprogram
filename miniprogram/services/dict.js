const api = require('./api');

const DICT_STORAGE_KEY = 'gym_booking_dicts_cache';

const TAG_STYLE_PALETTE = {
  primary: { bg: '#eff6ff', fg: '#1d4ed8', border: '#bfdbfe' },
  success: { bg: '#ecfdf5', fg: '#047857', border: '#a7f3d0' },
  warning: { bg: '#fffbeb', fg: '#b45309', border: '#fde68a' },
  danger: { bg: '#fef2f2', fg: '#b91c1c', border: '#fecaca' },
  default: { bg: '#f1f5f9', fg: '#475569', border: '#e2e8f0' }
};

let memoryDicts = null;
let inflightPromise = null;
let version = 0;
const listeners = new Set();

function notifyListeners() {
  listeners.forEach((fn) => {
    try {
      fn(version);
    } catch (err) {
      // ignore subscriber errors
    }
  });
}

function subscribe(listener) {
  if (typeof listener === 'function') {
    listeners.add(listener);
  }
}

function unsubscribe(listener) {
  listeners.delete(listener);
}

function getTagPalette(tagStyle) {
  const key = tagStyle ? String(tagStyle).toLowerCase() : 'default';
  return TAG_STYLE_PALETTE[key] || TAG_STYLE_PALETTE.default;
}

function readCachedDicts() {
  if (memoryDicts) {
    return memoryDicts;
  }
  try {
    const cached = wx.getStorageSync(DICT_STORAGE_KEY);
    if (cached && typeof cached === 'object') {
      memoryDicts = cached;
      return memoryDicts;
    }
  } catch (err) {
    // ignore storage errors
  }
  return {};
}

/**
 * 统一从后端 GET /api/dicts 拉取所有启用字典并缓存。
 * 所有业务分类与状态文案、配色一律以后端返回为准，前端绝不硬编码。
 */
function loadDicts(force = false) {
  if (!force && memoryDicts && Object.keys(memoryDicts).length > 0) {
    return Promise.resolve(memoryDicts);
  }
  if (!force && inflightPromise) {
    return inflightPromise;
  }

  inflightPromise = api.dict
    .getAllEnabled()
    .then((res) => {
      const grouped = (res && res.data) || {};
      memoryDicts = grouped;
      version += 1;
      try {
        wx.setStorageSync(DICT_STORAGE_KEY, grouped);
      } catch (err) {
        // ignore storage errors
      }
      notifyListeners();
      return grouped;
    })
    .catch((err) => {
      const fallback = readCachedDicts();
      if (fallback && Object.keys(fallback).length > 0) {
        return fallback;
      }
      throw err;
    })
    .finally(() => {
      inflightPromise = null;
    });

  return inflightPromise;
}

function refreshDicts() {
  return loadDicts(true);
}

function getDictItems(dictCode) {
  const all = readCachedDicts();
  const list = all && all[dictCode];
  return Array.isArray(list) ? list : [];
}

function getDictItem(dictCode, itemCode) {
  if (!dictCode || !itemCode) {
    return null;
  }
  const target = String(itemCode).trim().toUpperCase();
  const items = getDictItems(dictCode);
  return items.find((item) => String(item.itemCode || '').toUpperCase() === target) || null;
}

function getDictLabel(dictCode, itemCode, fallback = '') {
  const item = getDictItem(dictCode, itemCode);
  if (item && item.itemLabel) {
    return item.itemLabel;
  }
  return fallback || (itemCode ? String(itemCode) : '--');
}

function getDictTagStyle(dictCode, itemCode) {
  const item = getDictItem(dictCode, itemCode);
  const style = item && item.tagStyle ? String(item.tagStyle).toLowerCase() : 'default';
  return ['primary', 'success', 'warning', 'danger', 'default'].includes(style) ? style : 'default';
}

function buildDictMap(dictCode) {
  const map = {};
  getDictItems(dictCode).forEach((item) => {
    map[item.itemCode] = {
      label: item.itemLabel,
      tagStyle: item.tagStyle || 'default',
      remark: item.remark || ''
    };
  });
  return map;
}

function getDictVersion() {
  return version;
}

module.exports = {
  TAG_STYLE_PALETTE,
  getTagPalette,
  subscribe,
  unsubscribe,
  loadDicts,
  refreshDicts,
  getDictItems,
  getDictItem,
  getDictLabel,
  getDictTagStyle,
  buildDictMap,
  getDictVersion
};
