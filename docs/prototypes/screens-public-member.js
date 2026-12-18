window.SCREENS_PUBLIC_MEMBER = [
  {
    id: 'P01',
    role: 'PUBLIC',
    name: '登录与身份绑定页',
    navTitle: '登录与身份绑定',
    route: 'pages/auth/login',
    summary: '所有未登录用户的统一入口。先调用微信登录获取临时凭证提交后端换取系统会话；未绑定档案时须凭管理员发放的一次性绑定码核验绑定，严禁前端自选管理员。',
    dicts: ['role_type'],
    rules: [
      '微信 code 提交 POST /api/auth/wechat-login，由服务端核验并签发系统 Token；敏感密钥绝不入前端。',
      '已绑定单角色账号：登录成功后直达对应端首页（会员 M01 / 教练 C01 / 管理 A01）；多角色进入 P02。',
      '未绑定档案账号：输入管理员发放的一次性绑定码（会员/教练/初始管理员均受控校验）完成关联。',
      '底部“本地开发模拟身份”仅在非生产 dev 环境下启用，真实部署自动关闭。'
    ],
    links: [
      { id: 'P02', label: '身份入口页' },
      { id: 'M01', label: '会员首页' },
      { id: 'C01', label: '教练课表' },
      { id: 'A01', label: '管理工作台' }
    ],
    bodyHtml: `
      <div class="wx-card" style="text-align:center;padding:20px 14px;">
        <div style="width:52px;height:52px;border-radius:14px;background:#0f766e;color:#fff;font-size:22px;font-weight:800;display:flex;align-items:center;justify-content:center;margin:0 auto 10px;">GYM</div>
        <div style="font-size:16px;font-weight:700;">健身房会员预约管理</div>
        <div class="wx-muted" style="margin-top:4px;">单门店一体化预约与授课管理小程序</div>
        <div style="margin-top:16px;">
          <button class="wx-btn primary" data-goto="P02">微信一键登录</button>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">首次使用 · 安全绑定档案 <span class="wx-tag gray" data-dict="role_type">后端授信</span></div>
        <div class="wx-muted" style="margin-bottom:8px;">若微信尚未关联门店档案，请输入管理员提供的一次性绑定码完成认证：</div>
        <div class="wx-input">请输入 8 位一次性绑定码（如 M-8F2K9Q）</div>
        <div style="margin-top:10px;">
          <button class="wx-btn plain" data-goto="M01">核验绑定码并进入</button>
        </div>
      </div>

      <div class="wx-notice info">
        <strong>开发期本地演示入口（仅 dev 生效）：</strong><br/>
        <div class="wx-btn-row">
          <button class="wx-btn sm plain" data-goto="M01">模拟会员</button>
          <button class="wx-btn sm plain" data-goto="C01">模拟教练</button>
          <button class="wx-btn sm plain" data-goto="A01">模拟管理员</button>
        </div>
      </div>
    `
  },
  {
    id: 'P02',
    role: 'PUBLIC',
    name: '身份入口页',
    navTitle: '选择工作台入口',
    route: 'pages/auth/role-select',
    summary: '展示服务端 GET /api/me 实际授予的角色列表。单角色自动跳过此页直接进入对应端；仅多角色账号停留在此选择操作上下文。',
    dicts: ['role_type'],
    rules: [
      '展示的角色列表完全来自服务端认证上下文，前端无法伪造或新增角色入口。',
      '每次切换身份后，服务端接口仍会二次校验当前账号是否真实拥有该角色与数据归属权。'
    ],
    links: [
      { id: 'M01', label: '进入会员端' },
      { id: 'C01', label: '进入教练端' },
      { id: 'A01', label: '进入管理端' }
    ],
    backTo: 'P01',
    bodyHtml: `
      <div class="wx-notice info">当前账号经服务端核验拥有以下授权角色，请选择要进入的入口（单角色账号登录时将自动直达）：</div>
      <div class="wx-card" data-goto="M01">
        <div class="wx-card-title">会员端入口 <span class="wx-tag teal" data-dict="role_type">MEMBER</span></div>
        <div class="wx-muted">预约场地、教练一对一、团体课程；查看本人预约与授课记录。</div>
      </div>
      <div class="wx-card" data-goto="C01">
        <div class="wx-card-title">教练端入口 <span class="wx-tag blue" data-dict="role_type">COACH</span></div>
        <div class="wx-muted">查看本人课表与预约学员，登记到课情况与授课完成备注。</div>
      </div>
      <div class="wx-card" data-goto="A01">
        <div class="wx-card-title">管理端入口 <span class="wx-tag orange" data-dict="role_type">ADMIN</span></div>
        <div class="wx-muted">维护会员、教练、场地、排班与团课、数据字典及全店预约。</div>
      </div>
    `
  },
  {
    id: 'P03',
    role: 'PUBLIC',
    name: '个人中心页',
    navTitle: '个人中心',
    route: 'pages/common/profile',
    summary: '三端通用的个人资料与账号状态页。会员可见会员编号、资格状态与有效期；教练可见授课简介；支持修改允许自编辑的资料与退出登录。',
    dicts: ['role_type', 'member_status'],
    rules: [
      '会员资格状态与有效期为只读展示，仅管理员在管理端可变更。',
      '支持查看本人授课记录（会员）或历史授课（教练），并支持清除本地会话安全退出。'
    ],
    links: [
      { id: 'M08', label: '我的授课记录' },
      { id: 'P02', label: '切换身份（多角色）' },
      { id: 'P01', label: '退出登录' }
    ],
    tabbar: [
      { icon: '⌂', label: '首页', goto: 'M01' },
      { icon: '☰', label: '我的预约', goto: 'M06' },
      { icon: '☺', label: '我的', active: true, goto: 'P03' }
    ],
    bodyHtml: `
      <div class="wx-card" style="display:flex;align-items:center;gap:12px;">
        <div style="width:46px;height:46px;border-radius:50%;background:#ccfbf1;color:#0f766e;font-weight:700;display:flex;align-items:center;justify-content:center;">林</div>
        <div style="flex:1;">
          <div style="font-size:15px;font-weight:700;">林晓明 <span class="wx-tag teal" data-dict="role_type">会员</span></div>
          <div class="wx-muted">会员编号：M20260018</div>
        </div>
        <span class="wx-tag green" data-dict="member_status">资格有效</span>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">档案与资格信息</div>
        <div class="wx-row"><span class="wx-row-label">资格状态</span><span class="wx-row-val"><span class="wx-tag green" data-dict="member_status">有效</span></span></div>
        <div class="wx-row"><span class="wx-row-label">有效期至</span><span class="wx-row-val">2027-06-30</span></div>
        <div class="wx-row"><span class="wx-row-label">联系电话</span><span class="wx-row-val">138****6621（可修改）</span></div>
      </div>

      <div class="wx-card">
        <div class="wx-row" data-goto="M08"><span>我的授课与到课记录</span><span class="wx-muted">›</span></div>
        <div class="wx-row" data-goto="P02"><span>切换登录身份（多角色时显示）</span><span class="wx-muted">›</span></div>
        <div class="wx-row"><span>编辑允许修改的个人资料</span><span class="wx-muted">›</span></div>
      </div>

      <button class="wx-btn plain-danger" data-goto="P01">退出登录</button>
    `
  },
  {
    id: 'M01',
    role: 'MEMBER',
    name: '会员首页',
    navTitle: '健身房预约首页',
    route: 'pages/member/home',
    summary: '会员端主入口。上方展示本人会员资格状态与门店营业提示，中间突出三类预约入口，下方展示最近 2 条待进行预约。',
    dicts: ['member_status', 'reservation_type', 'reservation_status'],
    rules: [
      '会员资格最终状态由服务端实时判定：冻结（FROZEN）/停用（DISABLED）由管理员在 A02 手动维护；已过期（EXPIRED）按门店时区比对有效期截止日 valid_until 自动判定。',
      '处于冻结、停用或已过期状态时，顶部显示醒目警示条，新建预约被服务端拦截，已有未来预约不静默删除。',
      '严格区分三类预约入口：场地预约（独占时段）、私教一对一（单人教练时段）、团体课程（多人容量）。'
    ],
    links: [
      { id: 'M02', label: '场地预约' },
      { id: 'M03', label: '教练一对一' },
      { id: 'M04', label: '团体课程' },
      { id: 'M06', label: '我的预约' },
      { id: 'M07', label: '预约详情' }
    ],
    tabbar: [
      { icon: '⌂', label: '首页', active: true, goto: 'M01' },
      { icon: '☰', label: '我的预约', goto: 'M06' },
      { icon: '☺', label: '我的', goto: 'P03' }
    ],
    bodyHtml: `
      <div class="wx-card" style="background:linear-gradient(135deg,#0f766e,#115e59);color:#fff;border:none;">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <div style="font-size:14px;font-weight:700;">你好，林晓明</div>
          <span class="wx-tag green" data-dict="member_status">资格有效</span>
        </div>
        <div style="font-size:11px;opacity:0.9;margin-top:6px;">有效期至 2027-06-30 · 营业时间 08:00–22:00（可提前 7 天预约）</div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">选择预约类型 <span class="wx-tag gray" data-dict="reservation_type">三类预约</span></div>
        <div class="wx-grid-3">
          <div class="wx-entry-tile" data-goto="M02">
            <div class="wx-entry-icon">🏟</div>
            <div class="wx-entry-name">场地预约</div>
            <div class="wx-entry-desc">独占独立空间</div>
          </div>
          <div class="wx-entry-tile" data-goto="M03">
            <div class="wx-entry-icon">💪</div>
            <div class="wx-entry-name">教练一对一</div>
            <div class="wx-entry-desc">单人专属时段</div>
          </div>
          <div class="wx-entry-tile" data-goto="M04">
            <div class="wx-entry-icon">🔥</div>
            <div class="wx-entry-name">团体课程</div>
            <div class="wx-entry-desc">多人按席报名</div>
          </div>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>近期预约</span>
          <span style="font-size:11px;color:#0f766e;cursor:pointer;" data-goto="M06">查看全部 ›</span>
        </div>
        <div class="wx-row" data-goto="M07">
          <div>
            <div><span class="wx-tag blue" data-dict="reservation_type">团体课程</span> <strong>燃脂搏击操</strong></div>
            <div class="wx-muted">今天 19:00–20:00 · 操房 A · 陈教练</div>
          </div>
          <span class="wx-tag green" data-dict="reservation_status">有效</span>
        </div>
        <div class="wx-row" data-goto="M07">
          <div>
            <div><span class="wx-tag teal" data-dict="reservation_type">场地预约</span> <strong>多功能训练室 2</strong></div>
            <div class="wx-muted">明天 10:00–11:00 · 独占容量 1</div>
          </div>
          <span class="wx-tag green" data-dict="reservation_status">有效</span>
        </div>
      </div>
    `
  },
  {
    id: 'M02',
    role: 'MEMBER',
    name: '场地列表与可约时段页',
    navTitle: '场地预约',
    route: 'pages/member/venue-list',
    summary: '会员按场地类型（动态读取 venue_type 数据字典）与日期查询开放场地及可约时段；实时扣除已被独立预约、团课或关联一对一占用的时段。',
    dicts: ['venue_type', 'resource_status'],
    rules: [
      '顶部场地类型筛选胶囊完全来自后端数据字典 venue_type（管理员新增类型后小程序自动呈现）。',
      '时间区间左闭右开 [开始, 结束)，例如 19:00–20:00 与 20:00–21:00 可相邻预约。',
      '已过停止报名时间、已被团课占用或已被他人预约的时段自动置灰不可选；提交时服务端仍做事务加锁二次校验。'
    ],
    links: [{ id: 'M05', label: '进入预约确认页' }],
    backTo: 'M01',
    bodyHtml: `
      <div class="wx-chips" data-dict="venue_type">
        <span class="wx-chip active">全部类型</span>
        <span class="wx-chip">独立训练室</span>
        <span class="wx-chip">多功能室</span>
        <span class="wx-chip">操房</span>
      </div>

      <div class="wx-dates">
        <div class="wx-date-item active">今天<br/>12-18</div>
        <div class="wx-date-item">周六<br/>12-19</div>
        <div class="wx-date-item">周日<br/>12-20</div>
        <div class="wx-date-item">周一<br/>12-21</div>
        <div class="wx-date-item">周二<br/>12-22</div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>独立训练室 A</span>
          <div>
            <span class="wx-tag teal" data-dict="venue_type">独立训练室</span>
            <span class="wx-tag green" data-dict="resource_status">开放中</span>
          </div>
        </div>
        <div class="wx-muted">适合自主力量与功能性训练 · 独占容量 1</div>
        <div class="wx-slots">
          <div class="wx-slot busy">17:00-18:00<br/>已占用</div>
          <div class="wx-slot selected" data-goto="M05">18:00-19:00<br/>已选</div>
          <div class="wx-slot busy">19:00-20:00<br/>团课占用</div>
          <div class="wx-slot" data-goto="M05">20:00-21:00<br/>可约</div>
          <div class="wx-slot" data-goto="M05">21:00-22:00<br/>可约</div>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>多功能室 B</span>
          <div>
            <span class="wx-tag teal" data-dict="venue_type">多功能室</span>
            <span class="wx-tag green" data-dict="resource_status">开放中</span>
          </div>
        </div>
        <div class="wx-slots">
          <div class="wx-slot" data-goto="M05">18:00-19:00<br/>可约</div>
          <div class="wx-slot" data-goto="M05">19:00-20:00<br/>可约</div>
          <div class="wx-slot busy">20:00-21:00<br/>已占用</div>
        </div>
      </div>

      <button class="wx-btn primary" data-goto="M05">下一步：确认场地预约（18:00-19:00）</button>
    `
  },
  {
    id: 'M03',
    role: 'MEMBER',
    name: '教练列表与一对一时段页',
    navTitle: '教练一对一预约',
    route: 'pages/member/coach-list',
    summary: '会员浏览启用中的教练公开资料，选择日期查看教练可用的一对一时段；系统自动扣除该教练已发布的团课与已预约一对一时间。',
    dicts: ['resource_status', 'reservation_type'],
    rules: [
      '同一教练同一时段仅能承担一项授课安排：已发布团课（即使尚无人报名）同样占用该教练时段，不可再约一对一。',
      '默认仅独占教练时间（不强制绑定独立房间）；若管理员为特定排班配置了场地，则在确认页明确展示并联动场地冲突校验。'
    ],
    links: [{ id: 'M05', label: '进入预约确认页' }],
    backTo: 'M01',
    bodyHtml: `
      <div class="wx-dates">
        <div class="wx-date-item active">今天<br/>12-18</div>
        <div class="wx-date-item">周六<br/>12-19</div>
        <div class="wx-date-item">周日<br/>12-20</div>
        <div class="wx-date-item">周一<br/>12-21</div>
        <div class="wx-date-item">周二<br/>12-22</div>
      </div>

      <div class="wx-card">
        <div style="display:flex;gap:10px;align-items:center;">
          <div style="width:42px;height:42px;border-radius:10px;background:#eff6ff;color:#1d4ed8;font-weight:700;display:flex;align-items:center;justify-content:center;">陈</div>
          <div style="flex:1;">
            <div style="font-size:14px;font-weight:700;">陈志远 教练 <span class="wx-tag green" data-dict="resource_status">在岗可约</span></div>
            <div class="wx-muted">擅长：力量增肌 · 体态矫正 · 从业 6 年</div>
          </div>
        </div>
        <div class="wx-slots">
          <div class="wx-slot" data-goto="M05">17:00-18:00<br/>可约</div>
          <div class="wx-slot selected" data-goto="M05">18:00-19:00<br/>已选</div>
          <div class="wx-slot busy">19:00-20:00<br/>已排团课</div>
          <div class="wx-slot" data-goto="M05">20:00-21:00<br/>可约</div>
        </div>
      </div>

      <div class="wx-card">
        <div style="display:flex;gap:10px;align-items:center;">
          <div style="width:42px;height:42px;border-radius:10px;background:#fdf2f8;color:#be185d;font-weight:700;display:flex;align-items:center;justify-content:center;">周</div>
          <div style="flex:1;">
            <div style="font-size:14px;font-weight:700;">周雅琳 教练 <span class="wx-tag green" data-dict="resource_status">在岗可约</span></div>
            <div class="wx-muted">擅长：女性塑形 · 核心拉伸 · 瑜伽</div>
          </div>
        </div>
        <div class="wx-slots">
          <div class="wx-slot busy">18:00-19:00<br/>已约满</div>
          <div class="wx-slot" data-goto="M05">19:00-20:00<br/>可约</div>
          <div class="wx-slot" data-goto="M05">20:00-21:00<br/>可约</div>
        </div>
      </div>

      <button class="wx-btn primary" data-goto="M05">下一步：确认一对一预约（陈志远 18:00-19:00）</button>
    `
  },
  {
    id: 'M04',
    role: 'MEMBER',
    name: '团课列表与详情页',
    navTitle: '团体课程预约',
    route: 'pages/member/class-list',
    summary: '会员查看已发布团课场次、课程分类（字典驱动）、授课教练、上课场地及实时剩余名额；支持多位会员在容量上限内同时报名。',
    dicts: ['course_category', 'session_status'],
    rules: [
      '草稿状态场次不向会员展示；仅“已发布”场次可报名。',
      '团课容量支持多人报名（如 10 人），不得因为已有 1 人报名而拒绝第 2 位会员。',
      '满额场次按钮置灰显示“已满额”；高并发抢最后一个名额由后端数据库行锁保证无超额。'
    ],
    links: [{ id: 'M05', label: '进入预约确认页' }],
    backTo: 'M01',
    bodyHtml: `
      <div class="wx-chips" data-dict="course_category">
        <span class="wx-chip active">全部分类</span>
        <span class="wx-chip">燃脂有氧</span>
        <span class="wx-chip">力量塑形</span>
        <span class="wx-chip">瑜伽拉伸</span>
      </div>

      <div class="wx-dates">
        <div class="wx-date-item active">今天<br/>12-18</div>
        <div class="wx-date-item">周六<br/>12-19</div>
        <div class="wx-date-item">周日<br/>12-20</div>
        <div class="wx-date-item">周一<br/>12-21</div>
        <div class="wx-date-item">周二<br/>12-22</div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>燃脂搏击操（高阶）</span>
          <span class="wx-tag blue" data-dict="course_category">燃脂有氧</span>
        </div>
        <div class="wx-muted">19:00–20:00 · 陈志远教练 · 操房 A</div>
        <div class="wx-progress"><div class="wx-progress-fill" style="width:60%;"></div></div>
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <span class="wx-muted">已报 6 / 10 人 · <strong style="color:#0f766e;">余 4 席</strong></span>
          <button class="wx-btn sm primary" data-goto="M05">立即报名</button>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>核心普拉提塑形</span>
          <span class="wx-tag orange" data-dict="session_status">已满额</span>
        </div>
        <div class="wx-muted">20:00–21:00 · 周雅琳教练 · 多功能室 B</div>
        <div class="wx-progress"><div class="wx-progress-fill full" style="width:100%;"></div></div>
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <span class="wx-muted">已报 8 / 8 人 · 余 0 席</span>
          <button class="wx-btn sm disabled">已满额</button>
        </div>
      </div>
    `
  },
  {
    id: 'M05',
    role: 'MEMBER',
    name: '预约确认页',
    navTitle: '确认预约信息',
    route: 'pages/member/booking-confirm',
    summary: '三类预约共用的最终核对页，清晰展示预约类型、对象、时间区间、取消截止规则，并携带幂等请求标识提交服务端校验。',
    dicts: ['reservation_type'],
    rules: [
      '页面进入时自动生成一次幂等标识（requestId），按钮点击后进入 loading 态，网络重试不重复创建预约。',
      '服务端事务内重新校验：会员资格、资源状态、三类预约互查会员自身时间重叠、容量/资源占用。',
      '冲突或满额时返回明确中文提示（如“您在该时段已有其他预约”或“课程已满额”），不展示虚假成功。'
    ],
    links: [{ id: 'M07', label: '预约成功 → 预约详情' }],
    backTo: 'M04',
    bodyHtml: `
      <div class="wx-notice">提交前请核对预约对象与取消截止时间；服务端将最终校验资格、时间冲突与剩余名额。</div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>预约核对单</span>
          <span class="wx-tag blue" data-dict="reservation_type">团体课程</span>
        </div>
        <div class="wx-row"><span class="wx-row-label">预约项目</span><span class="wx-row-val">燃脂搏击操（高阶）</span></div>
        <div class="wx-row"><span class="wx-row-label">授课教练</span><span class="wx-row-val">陈志远</span></div>
        <div class="wx-row"><span class="wx-row-label">上课场地</span><span class="wx-row-val">操房 A</span></div>
        <div class="wx-row"><span class="wx-row-label">预约时段</span><span class="wx-row-val">2026-12-18 19:00–20:00</span></div>
        <div class="wx-row"><span class="wx-row-label">当前余量</span><span class="wx-row-val">余 4 / 10 席</span></div>
        <div class="wx-row"><span class="wx-row-label">取消规则</span><span class="wx-row-val">17:00 前可自助取消</span></div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">会员预约备注（选填）</div>
        <div class="wx-input">如有运动注意事项可简要备注...</div>
      </div>

      <button class="wx-btn primary" data-goto="M07">确认提交预约</button>
    `
  },
  {
    id: 'M06',
    role: 'MEMBER',
    name: '我的预约列表页',
    navTitle: '我的预约',
    route: 'pages/member/my-reservations',
    summary: '会员分页查询本人全部三类预约，支持按待进行 / 已结束 / 已取消筛选，严禁查询或越权操作他人预约。',
    dicts: ['reservation_type', 'reservation_status', 'attendance_status'],
    rules: [
      '服务端仅根据 Token 认证身份查询当前会员的预约记录，忽略前端任何篡改的 memberId。',
      '明确区分“预约状态”与“到课状态”，不把缺席、取消与已结束混为一谈。'
    ],
    links: [{ id: 'M07', label: '查看预约详情 / 取消' }],
    tabbar: [
      { icon: '⌂', label: '首页', goto: 'M01' },
      { icon: '☰', label: '我的预约', active: true, goto: 'M06' },
      { icon: '☺', label: '我的', goto: 'P03' }
    ],
    bodyHtml: `
      <div class="wx-tabs" data-dict="reservation_status">
        <div class="wx-tab active">待进行</div>
        <div class="wx-tab">已结束</div>
        <div class="wx-tab">已取消</div>
        <div class="wx-tab">全部</div>
      </div>

      <div class="wx-card" data-goto="M07">
        <div class="wx-card-title">
          <span><span class="wx-tag blue" data-dict="reservation_type">团体课程</span> 燃脂搏击操</span>
          <span class="wx-tag green" data-dict="reservation_status">有效</span>
        </div>
        <div class="wx-muted">2026-12-18 19:00–20:00 · 操房 A · 陈志远教练</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm plain" data-goto="M07">详情</button>
          <button class="wx-btn sm plain-danger" data-goto="M07">取消预约</button>
        </div>
      </div>

      <div class="wx-card" data-goto="M07">
        <div class="wx-card-title">
          <span><span class="wx-tag teal" data-dict="reservation_type">场地预约</span> 独立训练室 A</span>
          <span class="wx-tag green" data-dict="reservation_status">有效</span>
        </div>
        <div class="wx-muted">2026-12-19 18:00–19:00 · 独占空间</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm plain" data-goto="M07">详情</button>
          <button class="wx-btn sm plain-danger" data-goto="M07">取消预约</button>
        </div>
      </div>

      <div class="wx-card" data-goto="M07">
        <div class="wx-card-title">
          <span><span class="wx-tag orange" data-dict="reservation_type">教练一对一</span> 力量专项训练</span>
          <span class="wx-tag gray" data-dict="attendance_status">已到课</span>
        </div>
        <div class="wx-muted">2026-12-15 18:00–19:00 · 陈志远教练</div>
      </div>
    `
  },
  {
    id: 'M07',
    role: 'MEMBER',
    name: '预约详情与取消页',
    navTitle: '预约详情',
    route: 'pages/member/reservation-detail',
    summary: '展示单条预约的完整信息、到课及授课完成状态，在取消截止前支持会员自助取消并释放相应名额或资源。',
    dicts: ['reservation_type', 'reservation_status', 'attendance_status', 'teaching_status', 'cancel_reason_type'],
    rules: [
      '取消截止时间（如开课前 2 小时）前允许取消；已超时、已到课、已授课或已取消状态拒绝再次取消。',
      '取消团课报名：仅释放 1 个课程名额，不释放该场次占用的教练与场地。',
      '取消一对一或独立场地预约：同一事务内释放实际资源占用；重复点击取消保持幂等，不重复释放名额。'
    ],
    links: [
      { id: 'M06', label: '返回我的预约' },
      { id: 'M08', label: '查看我的授课记录' }
    ],
    backTo: 'M06',
    bodyHtml: `
      <div class="wx-card">
        <div class="wx-card-title">
          <span>燃脂搏击操（高阶）</span>
          <span class="wx-tag green" data-dict="reservation_status">有效</span>
        </div>
        <div class="wx-row"><span class="wx-row-label">预约类型</span><span class="wx-row-val"><span class="wx-tag blue" data-dict="reservation_type">团体课程</span></span></div>
        <div class="wx-row"><span class="wx-row-label">预约时段</span><span class="wx-row-val">2026-12-18 19:00–20:00</span></div>
        <div class="wx-row"><span class="wx-row-label">教练 / 场地</span><span class="wx-row-val">陈志远 · 操房 A</span></div>
        <div class="wx-row"><span class="wx-row-label">到课状态</span><span class="wx-row-val"><span class="wx-tag gray" data-dict="attendance_status">未登记</span></span></div>
        <div class="wx-row"><span class="wx-row-label">授课状态</span><span class="wx-row-val"><span class="wx-tag gray" data-dict="teaching_status">待授课</span></span></div>
        <div class="wx-row"><span class="wx-row-label">提交时间</span><span class="wx-row-val">2026-12-18 14:20</span></div>
      </div>

      <div class="wx-notice">自助取消截止：2026-12-18 17:00。取消团课仅释放您的名额，不影响课程正常开设。</div>

      <div class="wx-card">
        <div class="wx-card-title">取消原因（可选，来自字典）</div>
        <div class="wx-chips" data-dict="cancel_reason_type">
          <span class="wx-chip active">临时行程变更</span>
          <span class="wx-chip">身体不适</span>
          <span class="wx-chip">改约其他时段</span>
        </div>
      </div>

      <button class="wx-btn plain-danger" data-goto="M06">取消本次预约</button>
    `
  },
  {
    id: 'M08',
    role: 'MEMBER',
    name: '我的授课记录页',
    navTitle: '我的授课记录',
    route: 'pages/member/training-records',
    summary: '会员查询本人私教一对一与团课的到课结果及教练授课完成情况，确保每名学员只看到本人的出勤记录。',
    dicts: ['reservation_type', 'attendance_status', 'teaching_status'],
    rules: [
      '仅展示本人参与的授课类预约（一对一、团课）；场地自主训练不生成教练授课记录。',
      '团课中即使有多名学员，会员仅能看到本人到课状态及课程完成备注，不暴露其他学员名单。'
    ],
    links: [{ id: 'P03', label: '返回个人中心' }],
    backTo: 'P03',
    bodyHtml: `
      <div class="wx-card">
        <div class="wx-card-title">
          <span><span class="wx-tag orange" data-dict="reservation_type">教练一对一</span> 力量专项训练</span>
          <span class="wx-tag green" data-dict="attendance_status">已到课</span>
        </div>
        <div class="wx-muted">2026-12-15 18:00–19:00 · 陈志远教练</div>
        <div class="wx-row"><span class="wx-row-label">授课状态</span><span class="wx-row-val"><span class="wx-tag teal" data-dict="teaching_status">已完成</span></span></div>
        <div class="wx-row"><span class="wx-row-label">教练备注</span><span class="wx-row-val">深蹲动作稳定，下次可增加负重</span></div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span><span class="wx-tag blue" data-dict="reservation_type">团体课程</span> 燃脂搏击操</span>
          <span class="wx-tag red" data-dict="attendance_status">缺席</span>
        </div>
        <div class="wx-muted">2026-12-12 19:00–20:00 · 操房 A · 陈志远教练</div>
        <div class="wx-row"><span class="wx-row-label">授课状态</span><span class="wx-row-val"><span class="wx-tag teal" data-dict="teaching_status">已完成</span></span></div>
      </div>
    `
  }
];
