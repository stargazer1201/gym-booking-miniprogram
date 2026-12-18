const { request } = require('./request');

function fetchHealth() {
  return request({
    url: '/api/health',
    method: 'GET'
  });
}

module.exports = {
  fetchHealth
};
