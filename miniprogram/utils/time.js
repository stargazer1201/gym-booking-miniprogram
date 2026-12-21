function padZero(num) {
  return num < 10 ? `0${num}` : `${num}`;
}

const WEEK_LABELS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];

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
  let date = new Date(isoText);
  if (Number.isNaN(date.getTime())) {
    date = new Date(isoText.replace(/-/g, '/'));
  }
  if (Number.isNaN(date.getTime())) {
    return isoText;
  }
  return `${date.getFullYear()}-${padZero(date.getMonth() + 1)}-${padZero(date.getDate())} ${padZero(date.getHours())}:${padZero(date.getMinutes())}:${padZero(date.getSeconds())}`;
}

/**
 * 格式化为 YYYY-MM-DD HH:mm
 */
function formatDateTime(isoText) {
  if (!isoText || typeof isoText !== 'string') {
    return '--';
  }
  const match = isoText.match(/^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/);
  if (match) {
    return `${match[1]} ${match[2]}`;
  }
  return formatServerTime(isoText).slice(0, 16);
}

/**
 * 提取时间部分 HH:mm
 */
function extractTimeHM(isoText) {
  if (!isoText || typeof isoText !== 'string') {
    return '--:--';
  }
  const match = isoText.match(/(\d{2}:\d{2})/);
  return match ? match[1] : '--:--';
}

/**
 * 提取日期部分 YYYY-MM-DD
 */
function extractDateStr(isoText) {
  if (!isoText || typeof isoText !== 'string') {
    return '';
  }
  const match = isoText.match(/^(\d{4}-\d{2}-\d{2})/);
  return match ? match[1] : '';
}

/**
 * 格式化时间段 HH:mm–HH:mm
 */
function formatTimeRange(startIso, endIso) {
  return `${extractTimeHM(startIso)}–${extractTimeHM(endIso)}`;
}

/**
 * 格式化日期 + 时间段：YYYY-MM-DD HH:mm–HH:mm
 */
function formatDateAndRange(startIso, endIso) {
  const datePart = extractDateStr(startIso);
  const rangePart = formatTimeRange(startIso, endIso);
  return datePart ? `${datePart} ${rangePart}` : rangePart;
}

/**
 * 将 Date 对象格式化为 YYYY-MM-DD
 */
function formatDate(date) {
  const d = date instanceof Date ? date : new Date();
  return `${d.getFullYear()}-${padZero(d.getMonth() + 1)}-${padZero(d.getDate())}`;
}

/**
 * 获取今天起偏移 offsetDays 天的日期字符串 YYYY-MM-DD
 */
function getOffsetDateStr(offsetDays = 0) {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return formatDate(d);
}

/**
 * 构建未来 N 天日期条（包含今天）
 */
function buildDateStrip(days = 7) {
  const count = Math.max(1, Math.min(30, Number(days) || 7));
  const list = [];
  for (let i = 0; i < count; i += 1) {
    const d = new Date();
    d.setDate(d.getDate() + i);
    const fullDate = formatDate(d);
    let label = WEEK_LABELS[d.getDay()];
    if (i === 0) label = '今天';
    else if (i === 1) label = '明天';
    list.push({
      date: fullDate,
      label,
      shortDate: `${padZero(d.getMonth() + 1)}-${padZero(d.getDate())}`
    });
  }
  return list;
}

/**
 * 拼接后端 LocalDateTime 所需 ISO 格式：YYYY-MM-DDTHH:mm:00
 */
function toIsoLocalDateTime(dateStr, timeHM) {
  if (!dateStr || !timeHM) {
    return '';
  }
  const cleanTime = timeHM.length === 5 ? `${timeHM}:00` : timeHM;
  return `${dateStr}T${cleanTime}`;
}

/**
 * 生成唯一幂等请求键（用于 POST /api/reservations）
 */
function generateIdempotencyKey(prefix = 'res') {
  const now = Date.now().toString(36);
  const rand = Math.random().toString(36).slice(2, 10);
  return `${prefix}_${now}_${rand}`;
}

module.exports = {
  padZero,
  formatServerTime,
  formatDateTime,
  extractTimeHM,
  extractDateStr,
  formatTimeRange,
  formatDateAndRange,
  formatDate,
  getOffsetDateStr,
  buildDateStrip,
  toIsoLocalDateTime,
  generateIdempotencyKey
};
