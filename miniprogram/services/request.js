const { apiBaseUrl, requestTimeoutMs } = require('../config/env');

const TOKEN_STORAGE_KEY = 'gym_booking_auth_token';
const USER_STORAGE_KEY = 'gym_booking_user_info';
const ACTIVE_ROLE_STORAGE_KEY = 'gym_booking_active_role';

const pendingLocks = new Set();
let authRedirecting = false;

function getAuthToken() {
  try {
    return wx.getStorageSync(TOKEN_STORAGE_KEY) || '';
  } catch (err) {
    return '';
  }
}

function clearAuthStorage() {
  try {
    wx.removeStorageSync(TOKEN_STORAGE_KEY);
    wx.removeStorageSync(USER_STORAGE_KEY);
    wx.removeStorageSync(ACTIVE_ROLE_STORAGE_KEY);
  } catch (err) {
    // ignore storage errors
  }
  const app = typeof getApp === 'function' ? getApp() : null;
  if (app && app.globalData) {
    app.globalData.userInfo = null;
    app.globalData.activeRole = null;
  }
}

function buildQueryString(params) {
  if (!params || typeof params !== 'object') {
    return '';
  }
  const pairs = [];
  Object.keys(params).forEach((key) => {
    const val = params[key];
    if (val === undefined || val === null || val === '') {
      return;
    }
    pairs.push(`${encodeURIComponent(key)}=${encodeURIComponent(String(val))}`);
  });
  return pairs.length ? `?${pairs.join('&')}` : '';
}

function handleUnauthorized(message) {
  clearAuthStorage();
  if (authRedirecting) {
    return;
  }
  authRedirecting = true;
  wx.showToast({
    title: message || '登录已失效，请重新登录',
    icon: 'none',
    duration: 2000
  });
  setTimeout(() => {
    const pages = getCurrentPages();
    const currentRoute = pages.length ? pages[pages.length - 1].route : '';
    if (currentRoute !== 'pages/auth/login') {
      wx.reLaunch({
        url: '/pages/auth/login',
        complete() {
          authRedirecting = false;
        }
      });
    } else {
      authRedirecting = false;
    }
  }, 500);
}

/**
 * 统一请求封装：
 * - 统一拼接后端地址、query 参数与 Bearer Token
 * - 统一处理登录失效（401/UNAUTHORIZED）跳转、业务错误提示、超时与网络异常
 * - 支持 lockKey 防重复点击/并发重复提交；不对写请求自动重试
 */
function request(options) {
  const {
    url,
    method = 'GET',
    params = null,
    data = undefined,
    header = {},
    timeout = requestTimeoutMs,
    showLoading = false,
    loadingText = '请稍候...',
    showErrorToast = false,
    skipAuthRedirect = false,
    lockKey = ''
  } = options;

  const upperMethod = String(method).toUpperCase();
  const effectiveLockKey = lockKey || (upperMethod !== 'GET' ? `${upperMethod}:${url}` : '');
  const useLock = Boolean(lockKey);

  if (useLock && pendingLocks.has(effectiveLockKey)) {
    return Promise.reject({
      code: 'DUPLICATE_SUBMIT',
      message: '操作处理中，请勿重复点击'
    });
  }

  if (useLock) {
    pendingLocks.add(effectiveLockKey);
  }
  if (showLoading) {
    wx.showLoading({ title: loadingText, mask: true });
  }

  const token = getAuthToken();
  const mergedHeader = Object.assign(
    {
      'Content-Type': 'application/json'
    },
    token ? { Authorization: `Bearer ${token}` } : {},
    header
  );

  const query = buildQueryString(params);
  const fullUrl = `${apiBaseUrl}${url}${query}`;

  return new Promise((resolve, reject) => {
    wx.request({
      url: fullUrl,
      method: upperMethod,
      data,
      header: mergedHeader,
      timeout,
      success(res) {
        const body = res.data;
        if (res.statusCode >= 200 && res.statusCode < 300) {
          if (body && body.code === 'OK') {
            resolve(body);
            return;
          }
          const bizError = {
            code: (body && body.code) || 'BUSINESS_ERROR',
            message: (body && body.message) || '请求未通过业务校验',
            statusCode: res.statusCode,
            raw: body
          };
          if (bizError.code === 'UNAUTHORIZED' && !skipAuthRedirect) {
            handleUnauthorized(bizError.message);
          } else if (showErrorToast) {
            wx.showToast({ title: bizError.message, icon: 'none', duration: 2500 });
          }
          reject(bizError);
          return;
        }

        const httpError = {
          code: (body && body.code) || `HTTP_${res.statusCode}`,
          message: (body && body.message) || `服务返回异常状态（HTTP ${res.statusCode}）`,
          statusCode: res.statusCode,
          raw: body
        };
        if ((res.statusCode === 401 || httpError.code === 'UNAUTHORIZED') && !skipAuthRedirect) {
          handleUnauthorized(httpError.message);
        } else if (showErrorToast) {
          wx.showToast({ title: httpError.message, icon: 'none', duration: 2500 });
        }
        reject(httpError);
      },
      fail(err) {
        const isTimeout = err && typeof err.errMsg === 'string' && err.errMsg.includes('timeout');
        const netError = {
          code: isTimeout ? 'REQUEST_TIMEOUT' : 'NETWORK_ERROR',
          message: isTimeout
            ? '请求超时，请检查后端服务是否已启动或网络是否畅通'
            : '无法连接后端服务，请确认后端地址与本地服务状态',
          raw: err
        };
        if (showErrorToast) {
          wx.showToast({ title: netError.message, icon: 'none', duration: 2500 });
        }
        reject(netError);
      },
      complete() {
        if (useLock) {
          pendingLocks.delete(effectiveLockKey);
        }
        if (showLoading) {
          wx.hideLoading();
        }
      }
    });
  });
}

module.exports = {
  request,
  getAuthToken,
  clearAuthStorage,
  TOKEN_STORAGE_KEY,
  USER_STORAGE_KEY,
  ACTIVE_ROLE_STORAGE_KEY
};
