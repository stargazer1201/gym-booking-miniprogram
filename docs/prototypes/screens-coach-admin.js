window.SCREENS_COACH_ADMIN = [
  {
    id: 'C01',
    role: 'COACH',
    name: '教练我的课表页',
    navTitle: '我的课表',
    route: 'pages/coach/schedule',
    summary: '教练端首页。按日期展示本人已发布的团课与已被会员成功预约的一对一安排，不把空闲可约时段当成已接单课程。',
    dicts: ['reservation_type', 'session_status', 'teaching_status'],
    rules: [
      '教练不可自行发布或修改排班（由管理员统一维护）。',
      '服务端按当前教练身份强制过滤课表，修改请求参数无法越权查看其他教练课表。'
    ],
    links: [
      { id: 'C02', label: '授课详情与学员名单' },
      { id: 'C04', label: '历史授课记录' }
    ],
    tabbar: [
      { icon: '📅', label: '课表', active: true, goto: 'C01' },
      { icon: '📜', label: '历史授课', goto: 'C04' },
      { icon: '☺', label: '我的', goto: 'P03' }
    ],
    bodyHtml: `
      <div class="wx-dates">
        <div class="wx-date-item active">今天<br/>12-18</div>
        <div class="wx-date-item">周六<br/>12-19</div>
        <div class="wx-date-item">周日<br/>12-20</div>
        <div class="wx-date-item">周一<br/>12-21</div>
        <div class="wx-date-item">周二<br/>12-22</div>
      </div>

      <div class="wx-card" data-goto="C02">
        <div class="wx-card-title">
          <span><span class="wx-tag orange" data-dict="reservation_type">教练一对一</span> 18:00–19:00</span>
          <span class="wx-tag gray" data-dict="teaching_status">待授课</span>
        </div>
        <div class="wx-muted">预约学员：林晓明（M20260018）</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm plain" data-goto="C02">查看详情与登记 ›</button>
        </div>
      </div>

      <div class="wx-card" data-goto="C02">
        <div class="wx-card-title">
          <span><span class="wx-tag blue" data-dict="reservation_type">团体课程</span> 19:00–20:00</span>
          <span class="wx-tag green" data-dict="session_status">已发布</span>
        </div>
        <div style="font-size:13px;font-weight:600;margin-bottom:4px;">燃脂搏击操（高阶）</div>
        <div class="wx-muted">场地：操房 A · 已报名 6 / 10 人</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm primary" data-goto="C02">进入学员名单与到课登记</button>
        </div>
      </div>
    `
  },
  {
    id: 'C02',
    role: 'COACH',
    name: '授课详情与学员名单页',
    navTitle: '授课详情',
    route: 'pages/coach/session-detail',
    summary: '展示单节团课或一对一的详细安排与受限学员名单（仅包含授课所需必要字段），作为到课登记与授课完成登记入口。',
    dicts: ['session_status', 'attendance_status', 'teaching_status'],
    rules: [
      '隐私最小化：仅向负责本场次的教练展示学员姓名/会员编号/到课状态，不返回无关联系方式或微信标识。',
      '非本场次负责教练访问该接口直接返回 403 无权限。'
    ],
    links: [{ id: 'C03', label: '到课与授课完成登记' }],
    backTo: 'C01',
    bodyHtml: `
      <div class="wx-card">
        <div class="wx-card-title">
          <span>燃脂搏击操（高阶）</span>
          <span class="wx-tag green" data-dict="session_status">已发布</span>
        </div>
        <div class="wx-row"><span class="wx-row-label">时间</span><span class="wx-row-val">2026-12-18 19:00–20:00</span></div>
        <div class="wx-row"><span class="wx-row-label">场地</span><span class="wx-row-val">操房 A</span></div>
        <div class="wx-row"><span class="wx-row-label">报名人数</span><span class="wx-row-val">6 / 10 人</span></div>
        <div class="wx-row"><span class="wx-row-label">授课状态</span><span class="wx-row-val"><span class="wx-tag gray" data-dict="teaching_status">待授课</span></span></div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">本场预约学员（脱敏名单）</div>
        <div class="wx-row"><span>林晓明（M20260018）</span><span class="wx-tag green" data-dict="attendance_status">已到课</span></div>
        <div class="wx-row"><span>张晨（M20260024）</span><span class="wx-tag gray" data-dict="attendance_status">未登记</span></div>
        <div class="wx-row"><span>王思琪（M20260031）</span><span class="wx-tag red" data-dict="attendance_status">缺席</span></div>
      </div>

      <button class="wx-btn primary" data-goto="C03">去登记到课 / 授课完成</button>
    `
  },
  {
    id: 'C03',
    role: 'COACH',
    name: '到课登记与授课完成页',
    navTitle: '到课与授课登记',
    route: 'pages/coach/attendance-complete',
    summary: '教练对本人负责课程逐名登记学员到课/缺席，并在课程结束后登记授课完成情况与备注。',
    dicts: ['attendance_status', 'teaching_status'],
    rules: [
      '课程开始后方可登记到课；未操作保持“未登记”，绝不自动判定为“缺席”。',
      '课程结束后方可提交“授课完成”；提前完成、已取消场次登记或重复提交由服务端按规则拒绝或幂等处理。',
      '团课每位学员到课记录独立保存，会员端只能查看本人那一条。'
    ],
    links: [{ id: 'C04', label: '完成后查看历史授课' }],
    backTo: 'C02',
    bodyHtml: `
      <div class="wx-notice info">当前状态：课程进行中（允许逐名登记到课；20:00 课程结束后解锁“确认授课完成”）。</div>

      <div class="wx-card">
        <div class="wx-card-title">学员到课登记（逐名操作）</div>
        <div class="wx-row">
          <span>林晓明</span>
          <div style="display:flex;gap:4px;" data-dict="attendance_status">
            <span class="wx-tag green">✓ 已到课</span>
            <span class="wx-tag gray">缺席</span>
          </div>
        </div>
        <div class="wx-row">
          <span>张晨</span>
          <div style="display:flex;gap:4px;" data-dict="attendance_status">
            <span class="wx-tag gray">已到课</span>
            <span class="wx-tag gray">缺席</span>
          </div>
        </div>
        <div class="wx-row">
          <span>王思琪</span>
          <div style="display:flex;gap:4px;" data-dict="attendance_status">
            <span class="wx-tag gray">已到课</span>
            <span class="wx-tag red">✗ 缺席</span>
          </div>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">授课完成登记 <span class="wx-tag gray" data-dict="teaching_status">待授课</span></div>
        <div class="wx-input" style="min-height:56px;">填写本节授课完成情况与学员训练反馈备注...</div>
        <div style="margin-top:10px;">
          <button class="wx-btn primary" data-goto="C04">确认授课完成</button>
        </div>
      </div>
    `
  },
  {
    id: 'C04',
    role: 'COACH',
    name: '历史授课记录页',
    navTitle: '历史授课记录',
    route: 'pages/coach/history',
    summary: '教练按日期、类型查询本人已结束课程的到课统计与授课备注，便于复盘与答辩演示。',
    dicts: ['reservation_type', 'teaching_status'],
    rules: [
      '仅展示当前教练本人历史场次；已归档记录若需异常更正，由管理员在 A06 留痕处理。'
    ],
    links: [{ id: 'C02', label: '查看场次详情' }],
    tabbar: [
      { icon: '📅', label: '课表', goto: 'C01' },
      { icon: '📜', label: '历史授课', active: true, goto: 'C04' },
      { icon: '☺', label: '我的', goto: 'P03' }
    ],
    bodyHtml: `
      <div class="wx-chips" data-dict="reservation_type">
        <span class="wx-chip active">全部授课</span>
        <span class="wx-chip">团体课程</span>
        <span class="wx-chip">教练一对一</span>
      </div>

      <div class="wx-card" data-goto="C02">
        <div class="wx-card-title">
          <span><span class="wx-tag blue" data-dict="reservation_type">团体课程</span> 燃脂搏击操</span>
          <span class="wx-tag teal" data-dict="teaching_status">已完成</span>
        </div>
        <div class="wx-muted">2026-12-16 19:00–20:00 · 操房 A</div>
        <div class="wx-muted">实到 9 / 10 人（缺席 1 人）· 备注：整体节奏达标</div>
      </div>

      <div class="wx-card" data-goto="C02">
        <div class="wx-card-title">
          <span><span class="wx-tag orange" data-dict="reservation_type">教练一对一</span> 力量专项</span>
          <span class="wx-tag teal" data-dict="teaching_status">已完成</span>
        </div>
        <div class="wx-muted">2026-12-15 18:00–19:00 · 学员：林晓明（已到课）</div>
      </div>
    `
  },
  {
    id: 'A01',
    role: 'ADMIN',
    name: '管理工作台页',
    navTitle: '管理工作台',
    route: 'pages/admin/dashboard',
    summary: '管理端总控首页。只做必要的当日运行汇总与异常提醒，提供九宫格快速进入档案、排班、课程、预约、数据字典与规则配置。',
    dicts: ['member_status', 'session_status', 'reservation_status'],
    rules: [
      '所有 /api/admin/** 接口由服务端强校验 ADMIN 角色，会员或教练调用直接拒绝。',
      '工作台统计仅做当日必要汇总，不堆砌无关图表。'
    ],
    links: [
      { id: 'A02', label: '会员管理' },
      { id: 'A03', label: '教练与排班' },
      { id: 'A04', label: '场地与开放时段' },
      { id: 'A05', label: '团课与场次发布' },
      { id: 'A06', label: '门店预约与授课' },
      { id: 'A07', label: '数据字典管理' },
      { id: 'A08', label: '规则配置与日志' }
    ],
    tabbar: [
      { icon: '⊞', label: '工作台', active: true, goto: 'A01' },
      { icon: '📆', label: '排班课程', goto: 'A05' },
      { icon: '📋', label: '预约记录', goto: 'A06' },
      { icon: '⚙', label: '系统', goto: 'A07' }
    ],
    bodyHtml: `
      <div class="wx-grid-3">
        <div class="wx-kpi-box"><div class="wx-kpi-num">14</div><div class="wx-kpi-lbl">今日场次</div></div>
        <div class="wx-kpi-box"><div class="wx-kpi-num">38</div><div class="wx-kpi-lbl">今日有效预约</div></div>
        <div class="wx-kpi-box"><div class="wx-kpi-num" style="color:#b45309;">2</div><div class="wx-kpi-lbl">待补录授课</div></div>
      </div>

      <div class="wx-notice">提醒：今天有 1 节团课已满额，另有 2 节已结束课程待教练完成登记。</div>

      <div class="wx-card">
        <div class="wx-card-title">门店管理功能</div>
        <div class="wx-grid-3">
          <div class="wx-entry-tile" data-goto="A02"><div class="wx-entry-icon">👥</div><div class="wx-entry-name">会员管理</div></div>
          <div class="wx-entry-tile" data-goto="A03"><div class="wx-entry-icon">🧑‍🏫</div><div class="wx-entry-name">教练排班</div></div>
          <div class="wx-entry-tile" data-goto="A04"><div class="wx-entry-icon">🏟</div><div class="wx-entry-name">场地管理</div></div>
          <div class="wx-entry-tile" data-goto="A05"><div class="wx-entry-icon">🔥</div><div class="wx-entry-name">团课管理</div></div>
          <div class="wx-entry-tile" data-goto="A06"><div class="wx-entry-icon">📋</div><div class="wx-entry-name">预约/授课</div></div>
          <div class="wx-entry-tile" data-goto="A07" style="border-color:#c4b5fd;background:#f5f3ff;"><div class="wx-entry-icon">📖</div><div class="wx-entry-name" style="color:#6d28d9;">数据字典</div></div>
          <div class="wx-entry-tile" data-goto="A08"><div class="wx-entry-icon">⚙</div><div class="wx-entry-name">预约规则</div></div>
          <div class="wx-entry-tile" data-goto="A08"><div class="wx-entry-icon">🛡</div><div class="wx-entry-name">操作日志</div></div>
          <div class="wx-entry-tile" data-goto="P03"><div class="wx-entry-icon">☺</div><div class="wx-entry-name">个人中心</div></div>
        </div>
      </div>
    `
  },
  {
    id: 'A02',
    role: 'ADMIN',
    name: '会员档案管理页',
    navTitle: '会员档案管理',
    route: 'pages/admin/member-manage',
    summary: '管理员新增、编辑会员档案，维护资格状态与有效期，并生成一次性绑定码供会员安全关联微信账号。',
    dicts: ['member_status'],
    rules: [
      '修改会员状态为“冻结/停用”或到期后，不静默删除已有预约；新预约会被服务端拦截，已有预约需显式处理。',
      '绑定码一次性有效并记录签发与绑定日志，杜绝凭任意姓名/编号冒领档案。'
    ],
    links: [{ id: 'A01', label: '返回工作台' }],
    backTo: 'A01',
    bodyHtml: `
      <div class="wx-input">🔍 搜索会员姓名 / 编号...</div>
      <div class="wx-chips" data-dict="member_status">
        <span class="wx-chip active">全部</span>
        <span class="wx-chip">有效</span>
        <span class="wx-chip">冻结</span>
        <span class="wx-chip">停用</span>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>林晓明 · M20260018</span>
          <span class="wx-tag green" data-dict="member_status">有效</span>
        </div>
        <div class="wx-muted">有效期至：2027-06-30 · 微信状态：已绑定</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm plain">编辑档案</button>
          <button class="wx-btn sm plain">调状态/有效期</button>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>赵明宇 · M20260042</span>
          <span class="wx-tag orange" data-dict="member_status">冻结</span>
        </div>
        <div class="wx-muted">有效期至：2027-01-15 · 微信状态：待绑定（码：M-9K4P2A）</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm plain">复制绑定码</button>
          <button class="wx-btn sm plain">恢复有效</button>
        </div>
      </div>

      <button class="wx-btn primary">+ 新增会员档案并生成绑定码</button>
    `
  },
  {
    id: 'A03',
    role: 'ADMIN',
    name: '教练与可用时段管理页',
    navTitle: '教练与排班管理',
    route: 'pages/admin/coach-manage',
    summary: '管理员维护教练资料、账号绑定、启停状态，以及按明确日期配置的教练可用排班时段。',
    dicts: ['resource_status'],
    rules: [
      '教练可用时段代表“可接受一对一或排团课的排班范围”，本身不占用实际预约；会员预约或团课发布才产生占用。',
      '停用教练时不会静默删除已有排课，需由管理员按流程显式取消并留痕。'
    ],
    links: [{ id: 'A05', label: '去安排团课场次' }],
    backTo: 'A01',
    bodyHtml: `
      <div class="wx-card">
        <div class="wx-card-title">
          <span>陈志远 教练</span>
          <span class="wx-tag green" data-dict="resource_status">启用中</span>
        </div>
        <div class="wx-muted">专长：力量增肌 / 搏击操 · 微信已绑定</div>
        <div class="wx-row"><span class="wx-row-label">今日排班范围</span><span class="wx-row-val">14:00–21:00</span></div>
        <div class="wx-row"><span class="wx-row-label">已占用安排</span><span class="wx-row-val">一对一 ×1 · 团课 ×1</span></div>
        <div class="wx-btn-row">
          <button class="wx-btn sm primary">维护可用时段</button>
          <button class="wx-btn sm plain">编辑资料</button>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>周雅琳 教练</span>
          <span class="wx-tag green" data-dict="resource_status">启用中</span>
        </div>
        <div class="wx-muted">专长：普拉提 / 瑜伽拉伸 · 微信待绑定</div>
        <div class="wx-row"><span class="wx-row-label">今日排班范围</span><span class="wx-row-val">17:00–21:00</span></div>
        <div class="wx-btn-row">
          <button class="wx-btn sm primary">维护可用时段</button>
          <button class="wx-btn sm plain">生成绑定码</button>
        </div>
      </div>

      <button class="wx-btn primary">+ 新增教练档案</button>
    `
  },
  {
    id: 'A04',
    role: 'ADMIN',
    name: '场地与开放时段管理页',
    navTitle: '场地与开放时段',
    route: 'pages/admin/venue-manage',
    summary: '管理员维护可独立预约场地（场地类型直接来自 venue_type 数据字典，不写死）、启停状态及开放日期时段。',
    dicts: ['venue_type', 'resource_status'],
    rules: [
      '新建或编辑场地时，“场地类型”下拉完全动态读取数据字典 venue_type 的启用项。',
      '停用场地时若存在未来有效预约或团课，页面弹窗明确提醒，不会静默删单。'
    ],
    links: [{ id: 'A07', label: '维护场地类型字典' }],
    backTo: 'A01',
    bodyHtml: `
      <div class="wx-notice info">场地类型由 <strong data-goto="A07" style="text-decoration:underline;">数据字典（venue_type）</strong> 动态维护，可在字典中随时增删。</div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>独立训练室 A</span>
          <div>
            <span class="wx-tag teal" data-dict="venue_type">独立训练室</span>
            <span class="wx-tag green" data-dict="resource_status">开放中</span>
          </div>
        </div>
        <div class="wx-muted">今日开放：08:00–22:00 · 独占容量 1</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm primary">设置开放时段</button>
          <button class="wx-btn sm plain">编辑/停用</button>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>操房 A</span>
          <div>
            <span class="wx-tag teal" data-dict="venue_type">操房</span>
            <span class="wx-tag green" data-dict="resource_status">开放中</span>
          </div>
        </div>
        <div class="wx-muted">今日开放：09:00–21:00 · 用于团课及独占预约</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm primary">设置开放时段</button>
          <button class="wx-btn sm plain">编辑/停用</button>
        </div>
      </div>

      <button class="wx-btn primary">+ 新增场地</button>
    `
  },
  {
    id: 'A05',
    role: 'ADMIN',
    name: '团课模板与场次发布页',
    navTitle: '团课与场次管理',
    route: 'pages/admin/class-manage',
    summary: '管理课程模板与具体开课场次。发布场次时服务端统一校验教练和场地时间冲突并立即占用资源；支持整场取消并联动处理全部有效报名。',
    dicts: ['course_category', 'session_status', 'cancel_reason_type'],
    rules: [
      '草稿态不占用资源、会员不可见；点击“发布”在事务内校验并写入教练与场地资源占用。',
      '已发布且有报名的场次默认不直接原地改期，避免隐性冲突；需说明原因整场取消再建新场次。',
      '整场取消必须填写原因，同一事务将全部有效报名设为已取消并释放教练和场地，写入操作审计日志。'
    ],
    links: [{ id: 'A06', label: '查看门店预约记录' }],
    tabbar: [
      { icon: '⊞', label: '工作台', goto: 'A01' },
      { icon: '📆', label: '排班课程', active: true, goto: 'A05' },
      { icon: '📋', label: '预约记录', goto: 'A06' },
      { icon: '⚙', label: '系统', goto: 'A07' }
    ],
    bodyHtml: `
      <div class="wx-tabs">
        <div class="wx-tab active">具体场次管理</div>
        <div class="wx-tab">课程模板库</div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>燃脂搏击操（高阶）</span>
          <span class="wx-tag green" data-dict="session_status">已发布</span>
        </div>
        <div class="wx-muted">2026-12-18 19:00–20:00 · 陈志远 · 操房 A</div>
        <div class="wx-row"><span class="wx-row-label">分类 / 容量</span><span class="wx-row-val"><span class="wx-tag blue" data-dict="course_category">燃脂有氧</span> · 6 / 10 人</span></div>
        <div class="wx-btn-row">
          <button class="wx-btn sm plain" data-goto="A06">报名名单</button>
          <button class="wx-btn sm plain-danger">整场取消（填原因）</button>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>肩颈舒缓瑜伽</span>
          <span class="wx-tag gray" data-dict="session_status">草稿</span>
        </div>
        <div class="wx-muted">2026-12-19 10:00–11:00 · 周雅琳 · 多功能室 B · 12 人</div>
        <div class="wx-btn-row">
          <button class="wx-btn sm primary">冲突校验并发布</button>
          <button class="wx-btn sm plain">编辑草稿</button>
        </div>
      </div>

      <button class="wx-btn primary">+ 新建团课场次</button>
    `
  },
  {
    id: 'A06',
    role: 'ADMIN',
    name: '门店预约与授课记录管理页',
    navTitle: '预约与授课管理',
    route: 'pages/admin/reservation-manage',
    summary: '管理员全店视角查询全部三类预约及到课/授课记录，执行受控取消或异常更正，所有关键修改强制填写原因并留痕。',
    dicts: ['reservation_type', 'reservation_status', 'attendance_status', 'teaching_status', 'cancel_reason_type'],
    rules: [
      '支持按日期、类型、状态、会员、教练组合筛选。',
      '管理员受控取消与异常更正到课/授课结果均必填操作原因，并写入操作审计表（A08 可追溯）。'
    ],
    links: [{ id: 'A08', label: '查看操作审计日志' }],
    tabbar: [
      { icon: '⊞', label: '工作台', goto: 'A01' },
      { icon: '📆', label: '排班课程', goto: 'A05' },
      { icon: '📋', label: '预约记录', active: true, goto: 'A06' },
      { icon: '⚙', label: '系统', goto: 'A07' }
    ],
    bodyHtml: `
      <div class="wx-tabs">
        <div class="wx-tab active">全店预约</div>
        <div class="wx-tab">授课与到课记录</div>
      </div>

      <div class="wx-chips" data-dict="reservation_type">
        <span class="wx-chip active">全部类型</span>
        <span class="wx-chip">场地</span>
        <span class="wx-chip">一对一</span>
        <span class="wx-chip">团课</span>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>林晓明 · 燃脂搏击操</span>
          <span class="wx-tag green" data-dict="reservation_status">有效</span>
        </div>
        <div class="wx-muted">12-18 19:00–20:00 · 操房 A · 陈志远教练</div>
        <div class="wx-row"><span class="wx-row-label">到课 / 授课</span><span class="wx-row-val"><span class="wx-tag gray" data-dict="attendance_status">未登记</span> <span class="wx-tag gray" data-dict="teaching_status">待授课</span></span></div>
        <div class="wx-btn-row">
          <button class="wx-btn sm plain-danger">受控取消（留痕）</button>
          <button class="wx-btn sm plain">异常更正</button>
        </div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">
          <span>张晨 · 独立训练室 A</span>
          <span class="wx-tag gray" data-dict="reservation_status">已取消</span>
        </div>
        <div class="wx-muted">12-18 17:00–18:00 · 原因：会员自助取消</div>
      </div>
    `
  },
  {
    id: 'A07',
    role: 'ADMIN',
    name: '数据字典管理页',
    navTitle: '数据字典管理',
    route: 'pages/admin/dict-manage',
    summary: '统一管理全系统的业务分类字典与状态字典（sys_dict_type + sys_dict_item）。消除前端和业务表单里的硬编码枚举，支持按类型维护标签、配色、排序与启停。',
    dicts: ['sys_dict_type', 'sys_dict_item', 'venue_type', 'course_category', 'member_status', 'session_status', 'reservation_status', 'attendance_status', 'teaching_status'],
    rules: [
      '业务分类字典（场地类型 venue_type、团课分类 course_category、取消原因 cancel_reason_type）：完全支持新增、编辑、排序与停用。',
      '状态类字典（member_status、session_status、reservation_status、attendance_status、teaching_status、reservation_type）：标记“系统内置”，可统一管理中文展示名、标签配色与排序并下发小程序，但锁定核心 code 防误删破坏状态机。',
      '前端启动或进入页面时通过统一字典接口拉取最新字典配置并缓存展示。'
    ],
    links: [
      { id: 'A04', label: '查看场地类型生效处' },
      { id: 'A08', label: '预约规则与操作日志' }
    ],
    tabbar: [
      { icon: '⊞', label: '工作台', goto: 'A01' },
      { icon: '📆', label: '排班课程', goto: 'A05' },
      { icon: '📋', label: '预约记录', goto: 'A06' },
      { icon: '⚙', label: '系统', active: true, goto: 'A07' }
    ],
    bodyHtml: `
      <div class="wx-tabs" data-dict="sys_dict_type">
        <div class="wx-tab active">业务分类（可增删）</div>
        <div class="wx-tab">系统状态（内置保护）</div>
      </div>

      <div class="wx-chips" data-dict="sys_dict_type">
        <span class="wx-chip active">场地类型 venue_type</span>
        <span class="wx-chip">团课分类 course_category</span>
        <span class="wx-chip">取消原因 cancel_reason</span>
      </div>

      <div class="wx-card" data-dict="sys_dict_item">
        <div class="wx-card-title">
          <span>字典项列表 · venue_type</span>
          <button class="wx-btn sm primary">+ 新增项</button>
        </div>
        <div class="wx-row">
          <div><strong>独立训练室</strong><div class="wx-muted">code: PRIVATE_ROOM · 排序 1</div></div>
          <div style="display:flex;align-items:center;gap:6px;"><span class="wx-tag teal">标签色</span><span class="wx-tag green">启用</span></div>
        </div>
        <div class="wx-row">
          <div><strong>多功能室</strong><div class="wx-muted">code: MULTI_ROOM · 排序 2</div></div>
          <div style="display:flex;align-items:center;gap:6px;"><span class="wx-tag blue">标签色</span><span class="wx-tag green">启用</span></div>
        </div>
        <div class="wx-row">
          <div><strong>操房</strong><div class="wx-muted">code: STUDIO · 排序 3</div></div>
          <div style="display:flex;align-items:center;gap:6px;"><span class="wx-tag orange">标签色</span><span class="wx-tag green">启用</span></div>
        </div>
      </div>

      <div class="wx-card" data-dict="sys_dict_item">
        <div class="wx-card-title">
          <span>状态字典示例 · member_status</span>
          <span class="wx-tag gray">系统内置</span>
        </div>
        <div class="wx-muted" style="margin-bottom:6px;">可调整中文名、颜色和排序；核心编码锁定防误删：</div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;">
          <span class="wx-tag green">ACTIVE · 有效</span>
          <span class="wx-tag orange">FROZEN · 冻结</span>
          <span class="wx-tag red">DISABLED · 停用</span>
          <span class="wx-tag gray">EXPIRED · 已过期(自动)</span>
        </div>
      </div>
    `
  },
  {
    id: 'A08',
    role: 'ADMIN',
    name: '预约规则与操作日志页',
    navTitle: '规则配置与日志',
    route: 'pages/admin/settings-audit',
    summary: '集中维护门店营业时间、预约粒度、截止窗口等可配置参数，并提供关键管理操作的审计日志查询。',
    dicts: ['cancel_reason_type'],
    rules: [
      '营业时间、时段长度、提前预约天数、停止报名时间、自助取消截止时间全部落库可配，不写死在业务逻辑中。',
      '操作日志自动记录管理取消、整场取消、档案绑定变更、授课异常更正的操作人、时间、对象与原因。'
    ],
    links: [{ id: 'A07', label: '返回数据字典管理' }],
    backTo: 'A01',
    bodyHtml: `
      <div class="wx-tabs">
        <div class="wx-tab active">门店预约规则</div>
        <div class="wx-tab">关键操作日志</div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">时间与预约窗口配置</div>
        <div class="wx-row"><span class="wx-row-label">门店时区</span><span class="wx-row-val">Asia/Shanghai</span></div>
        <div class="wx-row"><span class="wx-row-label">营业时间</span><span class="wx-row-val">08:00 – 22:00</span></div>
        <div class="wx-row"><span class="wx-row-label">默认时段粒度</span><span class="wx-row-val">60 分钟</span></div>
        <div class="wx-row"><span class="wx-row-label">可提前预约天数</span><span class="wx-row-val">7 天</span></div>
        <div class="wx-row"><span class="wx-row-label">停止报名提前量</span><span class="wx-row-val">开课前 30 分钟</span></div>
        <div class="wx-row"><span class="wx-row-label">自助取消截止</span><span class="wx-row-val">开课前 2 小时</span></div>
        <div style="margin-top:10px;"><button class="wx-btn primary">保存规则配置</button></div>
      </div>

      <div class="wx-card">
        <div class="wx-card-title">最近审计日志预览</div>
        <div class="wx-row">
          <div><strong>管理员整场取消</strong><div class="wx-muted">对象：燃脂操 #102 · 原因：教练临时病假</div></div>
          <span class="wx-muted">14:10</span>
        </div>
        <div class="wx-row">
          <div><strong>更正到课状态</strong><div class="wx-muted">对象：预约 #208 · 原因：现场漏签补录</div></div>
          <span class="wx-muted">11:35</span>
        </div>
      </div>
    `
  }
];
