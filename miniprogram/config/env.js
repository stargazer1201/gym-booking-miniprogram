/**
 * 小程序运行环境配置。
 * 注意：
 * 1. 微信开发者工具模拟器本机联调可使用 http://127.0.0.1:8080。
 * 2. 真机预览不可使用 localhost/127.0.0.1，需改为开发机局域网 IP（如 http://192.168.x.x:8080）。
 * 3. 正式上线需配置备案 HTTPS 域名并在微信公众平台加入合法域名白名单，且应将 enableDevLogin 设为 false。
 */
const ENV_CONFIG = {
  apiBaseUrl: 'http://127.0.0.1:8080',
  requestTimeoutMs: 10000,
  enableDevLogin: true
};

module.exports = ENV_CONFIG;
