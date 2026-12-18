function padZero(num) {
  return num < 10 ? `0${num}` : `${num}`;
}

/**
 * 将后端返回的 ISO 时间字符串格式化为 YYYY-MM-DD HH:mm:ss（门店时区展示）。
 */
function formatServerTime(isoText) {
  if (!isoText || typeof isoText !== 'string') {
    return '--';
  }
  const match = isoText.match(/^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2}:\d{2})/);
  if (match) {
    return `${match[1]} ${match[2]}`;
  }
  const date = new Date(isoText);
  if (Number.isNaN(date.getTime())) {
    return isoText;
  }
  return `${date.getFullYear()}-${padZero(date.getMonth() + 1)}-${padZero(date.getDate())} ${padZero(date.getHours())}:${padZero(date.getMinutes())}:${padZero(date.getSeconds())}`;
}

module.exports = {
  formatServerTime
};
