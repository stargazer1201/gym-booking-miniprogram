const { apiBaseUrl, requestTimeoutMs } = require('../config/env');

const TOKEN_STORAGE_KEY = 'gym_booking_auth_token';

function getAuthToken() {
  try {
    return wx.getStorageSync(TOKEN_STORAGE_KEY) || '';
  } catch (err) {
    return '';
  }
}

/**
 * 统一请求封装：
 * - 统一拼接后端地址、附加会话令牌（如存在）
 * - 统一处理超时、网络失败、HTTP 异常与业务错误码
 * - 不对写请求自动重试，避免预约/取消产生重复提交
 */
function request(options) {
  const {
    url,
    method = 'GET',
    data = undefined,
    header = {},
    timeout = requestTimeoutMs
  } = options;

  const token = getAuthToken();
  const mergedHeader = Object.assign(
    {
      'Content-Type': 'application/json'
    },
    token ? { Authorization: `Bearer ${token}` } : {},
    header
  );

  return new Promise((resolve, reject) => {
    wx.request({
      url: `${apiBaseUrl}${url}`,
      method,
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
          reject({
            code: (body && body.code) || 'BUSINESS_ERROR',
            message: (body && body.message) || '请求未通过业务校验',
            statusCode: res.statusCode,
            raw: body
          });
          return;
        }

        reject({
          code: (body && body.code) || `HTTP_${res.statusCode}`,
          message: (body && body.message) || `服务返回异常状态（HTTP ${res.statusCode}）`,
          statusCode: res.statusCode,
          raw: body
        });
      },
      fail(err) {
        const isTimeout = err && typeof err.errMsg === 'string' && err.errMsg.includes('timeout');
        reject({
          code: isTimeout ? 'REQUEST_TIMEOUT' : 'NETWORK_ERROR',
          message: isTimeout
            ? '请求超时，请检查后端服务是否已启动或网络是否畅通'
            : '无法连接后端服务，请确认后端地址与本地服务状态',
          raw: err
        });
      }
    });
  });
}

module.exports = {
  request,
  TOKEN_STORAGE_KEY
};
