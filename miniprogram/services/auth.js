const api = require('./api');
const {
  TOKEN_STORAGE_KEY,
  USER_STORAGE_KEY,
  ACTIVE_ROLE_STORAGE_KEY,
  clearAuthStorage
} = require('./request');

const ROLE_HOME_MAP = {
  MEMBER: '/pages/member/home',
  COACH: '/pages/coach/schedule',
  ADMIN: '/pages/admin/dashboard'
};

function getToken() {
  try {
    return wx.getStorageSync(TOKEN_STORAGE_KEY) || '';
  } catch (err) {
    return '';
  }
}

function setToken(token) {
  try {
    wx.setStorageSync(TOKEN_STORAGE_KEY, token || '');
  } catch (err) {
    // ignore
  }
}

function getCachedUser() {
  const app = typeof getApp === 'function' ? getApp() : null;
  if (app && app.globalData && app.globalData.userInfo) {
    return app.globalData.userInfo;
  }
  try {
    const u = wx.getStorageSync(USER_STORAGE_KEY);
    return u && typeof u === 'object' ? u : null;
  } catch (err) {
    return null;
  }
}

function setCachedUser(userInfo) {
  const app = typeof getApp === 'function' ? getApp() : null;
  if (app && app.globalData) {
    app.globalData.userInfo = userInfo || null;
  }
  try {
    if (userInfo) {
      wx.setStorageSync(USER_STORAGE_KEY, userInfo);
    } else {
      wx.removeStorageSync(USER_STORAGE_KEY);
    }
  } catch (err) {
    // ignore
  }
}

function getActiveRole() {
  const app = typeof getApp === 'function' ? getApp() : null;
  if (app && app.globalData && app.globalData.activeRole) {
    return app.globalData.activeRole;
  }
  try {
    return wx.getStorageSync(ACTIVE_ROLE_STORAGE_KEY) || '';
  } catch (err) {
    return '';
  }
}

function setActiveRole(role) {
  const normalized = role ? String(role).toUpperCase() : '';
  const app = typeof getApp === 'function' ? getApp() : null;
  if (app && app.globalData) {
    app.globalData.activeRole = normalized || null;
  }
  try {
    if (normalized) {
      wx.setStorageSync(ACTIVE_ROLE_STORAGE_KEY, normalized);
    } else {
      wx.removeStorageSync(ACTIVE_ROLE_STORAGE_KEY);
    }
  } catch (err) {
    // ignore
  }
}

function getUserRoles(userInfo) {
  if (!userInfo || !Array.isArray(userInfo.roles)) {
    return [];
  }
  return userInfo.roles;
}

function saveLoginResult(loginData) {
  if (!loginData) {
    return null;
  }
  if (loginData.token) {
    setToken(loginData.token);
  }
  if (loginData.user) {
    setCachedUser(loginData.user);
    const roles = getUserRoles(loginData.user);
    if (roles.length === 1) {
      setActiveRole(roles[0]);
    } else if (roles.length > 1) {
      const current = getActiveRole();
      if (!roles.includes(current)) {
        setActiveRole('');
      }
    } else {
      setActiveRole('');
    }
  }
  return loginData.user || null;
}

function refreshMe(options = {}) {
  return api.auth.getMe(options).then((res) => {
    const user = res && res.data ? res.data : null;
    if (user) {
      setCachedUser(user);
      const roles = getUserRoles(user);
      const current = getActiveRole();
      if (roles.length === 1) {
        setActiveRole(roles[0]);
      } else if (roles.length > 1 && current && !roles.includes(current)) {
        setActiveRole('');
      } else if (roles.length === 0) {
        setActiveRole('');
      }
    }
    return user;
  });
}

function logout() {
  const token = getToken();
  const done = () => {
    clearAuthStorage();
    wx.reLaunch({ url: '/pages/auth/login' });
  };
  if (!token) {
    done();
    return Promise.resolve();
  }
  return api.auth
    .logout()
    .catch(() => null)
    .finally(() => {
      done();
    });
}

function getRoleHomeUrl(role) {
  return ROLE_HOME_MAP[role] || '/pages/auth/login';
}

function navigateToRoleHome(role) {
  const normalized = String(role || '').toUpperCase();
  if (!ROLE_HOME_MAP[normalized]) {
    wx.reLaunch({ url: '/pages/auth/login' });
    return;
  }
  setActiveRole(normalized);
  wx.reLaunch({ url: ROLE_HOME_MAP[normalized] });
}

/**
 * 登录后根据服务端授予的角色自动分流：
 * - 无角色（needBinding）：留在 P01 绑定码区域
 * - 单角色：直接跳转对应端首页
 * - 多角色：跳转 P02 身份入口页
 */
function routeAfterAuth(userInfo) {
  const roles = getUserRoles(userInfo);
  if (!userInfo || userInfo.needBinding || roles.length === 0) {
    return false;
  }
  if (roles.length === 1) {
    navigateToRoleHome(roles[0]);
    return true;
  }
  wx.reLaunch({ url: '/pages/auth/role-select' });
  return true;
}

/**
 * 页面级登录与角色守卫：
 * 仅做前端交互引导，真实鉴权由服务端每个接口强校验。
 */
function ensurePageAuth(requiredRole) {
  const token = getToken();
  if (!token) {
    wx.reLaunch({ url: '/pages/auth/login' });
    return Promise.reject({ code: 'UNAUTHORIZED', message: '请先登录' });
  }
  return refreshMe().then((user) => {
    const roles = getUserRoles(user);
    if (!user || roles.length === 0) {
      wx.reLaunch({ url: '/pages/auth/login' });
      return Promise.reject({ code: 'NEED_BINDING', message: '请先使用绑定码关联档案' });
    }
    if (requiredRole && !roles.includes(requiredRole)) {
      wx.showToast({ title: '当前账号未授权访问该端', icon: 'none' });
      setTimeout(() => {
        routeAfterAuth(user);
      }, 600);
      return Promise.reject({ code: 'FORBIDDEN', message: '无权访问该角色页面' });
    }
    if (requiredRole) {
      setActiveRole(requiredRole);
    } else if (!getActiveRole() && roles.length > 0) {
      setActiveRole(roles[0]);
    }
    return user;
  });
}

module.exports = {
  ROLE_HOME_MAP,
  getToken,
  setToken,
  clearAuthStorage,
  getCachedUser,
  setCachedUser,
  getActiveRole,
  setActiveRole,
  getUserRoles,
  saveLoginResult,
  refreshMe,
  logout,
  getRoleHomeUrl,
  navigateToRoleHome,
  routeAfterAuth,
  ensurePageAuth
};
