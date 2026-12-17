# 乐享生活本地生活服务平台

本项目基于 GitHub 开源仓库 [cs001020/hmdp](https://github.com/cs001020/hmdp)（黑马点评）搭建，原项目来自 B 站
[黑马程序员 Redis 教程](https://www.bilibili.com/video/BV1cr4y1671t)（实战篇从 P24 开始），在此基础上改名为“乐享生活”，并做了以下调整：

- 异步下单由 **Redis Stream（stream.orders）改为 RabbitMQ**；
- 前端由 **Vue2 + Element UI 升级为 Vue3 + Element Plus**（静态文件本地引入，可离线使用）；
- 前端页面由原来的**手机 H5 布局改为电脑版（桌面端）布局**，窗口宽度小于 1024px 时自动回退为原来的手机版布局；
- 新增 **Vite 工程化前端** `frontend/lexiang-web`（Vue3 + Vite + Vue Router 单页应用），原来的静态前端 `frontend/nginx-1.18.0` 保留；
- 一人一单采用 **Lua 脚本 + Redis 集合**，并在数据库订单表上加 **(user_id, voucher_id) 唯一索引** 兜底。

## 技术栈

| 分类 | 技术 |
| --- | --- |
| 后端 | Spring Boot 2.7.4、MyBatis-Plus 3.5.2、Redisson 3.17.7、Hutool |
| 数据库 | MySQL |
| 缓存 | Redis（Lettuce 连接池） |
| 消息队列 | RabbitMQ（spring-boot-starter-amqp） |
| 前端 | Vue 3.5、Element Plus 2.9、Axios，Nginx 1.18 托管静态页面并反向代理 `/api` |

## 功能列表

- **用户**：手机号 + 验证码登录（Redis 保存登录 token）、退出登录、个人主页、签到（Bitmap）
- **商户**：商户分类、商户列表、商户详情（Redis 缓存）、按距离查询附近商户（GEO）
- **探店笔记**：发布笔记、热门笔记、笔记详情、点赞及点赞排行
- **关注**：关注 / 取关、共同关注、关注推送（Feed 流，滚动分页）
- **优惠券秒杀**：新增秒杀券、优惠券列表、秒杀抢购（Lua 预扣库存 + RabbitMQ 异步下单）
- **图片上传**：笔记图片上传与删除

## 一人一单方案

1. **抢购入口（Redis）**：`seckill.lua` 在一次原子执行中完成
   - 判断库存 `seckill:stock:{voucherId}` 是否充足；
   - 用 `SISMEMBER seckill:order:{voucherId} userId` 判断用户是否已经下过单；
   - 扣减库存，并用 `SADD` 把用户加入已下单集合。
2. **数据库兜底**：`tb_voucher_order` 上有唯一索引 `uk_user_voucher (user_id, voucher_id)`，
   即使 Redis 数据丢失或消息重复，数据库也会拒绝同一用户对同一张券的第二笔订单。
3. 旧版“Redisson 分布式锁 + 查询数据库历史订单”的实现保留在 `VoucherOrderServiceImpl` 中，但已注释，仅作对照。

## RabbitMQ 异步下单流程

```
前端抢购请求
   │
   ▼
seckill.lua（Redis 原子校验库存 + 一人一单 + 预扣库存）
   │ 返回 0 表示有资格
   ▼
SeckillOrderProducer 发送订单消息 ──► seckill.order.exchange（direct） ──► seckill.order.queue
   │ 发送失败：seckill_rollback.lua 回补 Redis 库存、移除已下单记录，返回“下单失败”
   ▼
SeckillOrderConsumer（@RabbitListener）──► 订单入库 MySQL（唯一索引兜底）
   │ 消费失败：本地重试最多 3 次
   ▼
重试耗尽 ──► seckill.order.dlx ──► seckill.order.dlq（死信队列，记录告警日志，人工处理）
```

可靠性设计：

- **生产者确认（publisher confirm）**：`publisher-confirm-type: correlated`，发送后同步等待 broker 确认
  （超时时间 `lexiang.seckill.confirm-timeout`，默认 3000ms）。
- **消息退回（publisher returns）**：`publisher-returns: true` + `mandatory: true`，消息无法路由到队列时视为发送失败。
- **发送失败补偿**：执行 `seckill_rollback.lua`，只有该用户确实在已下单集合中时才回补库存，避免重复补偿导致库存虚增。
  注意：confirm/returns 的异步回调只能记录日志，同步发送失败才走补偿。
- **持久化**：交换机和队列均为 durable。
- **消费重试与死信**：`listener.simple.retry` 最多尝试 3 次，`default-requeue-rejected: false`，重试耗尽后进入死信队列 `seckill.order.dlq`。
- **消费幂等**：
  - 同一订单 id 已入库（消息重复投递）直接跳过；
  - 唯一索引 `uk_user_voucher` 冲突时抛出内部异常触发事务回滚（撤回本次扣减的数据库库存），外层捕获后直接确认消息，不再重试。

相关代码：

- `src/main/resources/seckill.lua`、`src/main/resources/seckill_rollback.lua`
- `src/main/java/com/hmdp/config/RabbitMQConfig.java`
- `src/main/java/com/hmdp/mq/`（MqConstants、SeckillOrderProducer、SeckillOrderConsumer）
- `src/main/java/com/hmdp/service/impl/VoucherOrderServiceImpl.java`

## 目录结构

```
lexiang
├── pom.xml
├── hmdp.sql                     # 数据库初始化脚本（含 uk_user_voucher 唯一索引）
├── sql/add_uk_user_voucher.sql  # 已有数据库的增量脚本
├── src/main/java/com/hmdp       # 后端代码
├── src/main/resources           # application.yaml、Lua 脚本、Mapper XML
├── frontend/nginx-1.18.0        # 旧前端：静态页面（html/hmdp）与 Nginx（Windows 版 nginx.exe）
└── frontend/lexiang-web         # 新前端：Vite 工程（Vue3 + Vue Router 单页应用），构建产物在 dist/
```

## 启动步骤

### 1. MySQL

先创建数据库 `hmdp`（脚本本身不包含建库语句），再导入脚本：

```bash
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS hmdp DEFAULT CHARACTER SET utf8mb4;"
mysql -uroot -p hmdp < hmdp.sql
```

如果是**已经导入过旧版 hmdp.sql 的数据库**，只需执行增量脚本加上唯一索引：

```bash
mysql -uroot -p < sql/add_uk_user_voucher.sql
```

执行前先确认没有重复订单：

```sql
SELECT user_id, voucher_id, COUNT(*) c FROM tb_voucher_order GROUP BY user_id, voucher_id HAVING c > 1;
```

然后修改 `src/main/resources/application.yaml` 中的数据库账号密码（默认 root / 001020）。

### 2. Redis

启动 Redis，默认 `localhost:6379`，配置文件中的密码默认为 `001020`，请按实际情况修改或删除。

秒杀券的库存在**新增秒杀券**时写入 Redis（`seckill:stock:{voucherId}`）。如果数据库里已有秒杀券，需要手动写入，例如：

```bash
redis-cli -a 001020 SET seckill:stock:1 100
```

### 3. RabbitMQ

启动 RabbitMQ，默认 `localhost:5672`，账号密码 `guest / guest`，vhost `/`（guest 只能本机连接）。

交换机和队列（`seckill.order.exchange`、`seckill.order.queue`、`seckill.order.dlx`、`seckill.order.dlq`）
由后端启动时自动声明，**不需要手动创建**。可以在管理界面 http://localhost:15672 查看。

### 4. 启动后端

后端端口 **8081**。

```bash
mvn -DskipTests package
java -jar target/hmdp-1.0-SNAPSHOT.jar
```

或者在 IDEA 中直接运行 `com.hmdp.HmDianPingApplication`。

### 5. 启动前端 Nginx

前端位于 `frontend/nginx-1.18.0`，页面在 `html/hmdp` 下，Nginx 监听 **8080**，`/api` 反向代理到后端 `127.0.0.1:8081`。

Windows：

```bat
cd frontend\nginx-1.18.0
start nginx.exe
```

修改配置后重新加载：`nginx.exe -s reload`；停止：`nginx.exe -s stop`。

浏览器访问：http://localhost:8080

### 6. 图片上传路径

`SystemConstants.IMAGE_UPLOAD_DIR` 默认是 Windows 路径 `C:\JetBrainsProjects\WebStormProjects\nginx-1.18.0\html\hmdp\imgs`，
请改成本机 `frontend/nginx-1.18.0/html/hmdp/imgs` 的实际路径，否则发布笔记时上传图片会失败。

### 7. 前端说明（Vue3 + Element Plus，电脑版布局）

前端是静态页面，位于 `frontend/nginx-1.18.0/html/hmdp`，共 10 个页面：
`index`、`login`、`login2`、`shop-list`、`shop-detail`、`blog-detail`、`blog-edit`、`info`、`info-edit`、`other-info`。

- **框架**：Vue 3.5.13（`js/vue.global.js`）+ Element Plus 2.9.1（`js/element-plus.full.min.js`、`css/element-plus.css`），均为本地文件；
  `js/vue3-setup.js` 负责创建应用并注册 Element Plus、全局组件（顶部导航 `top-nav`、底部导航 `foot-bar`）。
- **Vue3 样式兼容**：`css/element-plus-compat.css` 修正 Element Plus 与原 Element UI 的控件尺寸、颜色差异，保持原来的橙色（`#ff6633`）风格。
- **电脑版布局**：新增 `css/desktop.css` 和 `js/topnav.js`，只在 `@media (min-width: 1024px)` 下生效：
  - **顶部导航栏**（`top-nav` 组件）替代手机版底部导航：logo“乐享生活”、城市“杭州”、搜索框（回车或点击“搜索”跳转 `shop-list.html?keyword=xxx`，
    调用已有接口 `/shop/of/name`）、首页 / 发布笔记 / 消息（暂未开放）/ 我的，以及登录状态（已登录显示头像和昵称，未登录显示“登录 / 注册”）。
    导航栏固定在顶部，铺满整个窗口宽度。
  - **首页**：分类入口横向排成一行，探店笔记为 4 列卡片网格（1024~1279px 时为 3 列）。
  - **商户列表**：左侧排序 / 筛选栏，右侧两列商户卡片。
  - **商户详情**：左侧为优惠券和网友评价，右侧为商户信息（图片、评分、地址）和营业时间。
  - **笔记详情**：左侧为图片轮播和点赞 / 评论栏，右侧为作者、正文、关联商户和评价。
  - **登录页**：居中的 440px 白色卡片；**个人主页 / 他人主页**：居中的 1000px 卡片；**发布笔记 / 资料编辑**：居中的 860px 卡片。
  - 内容区居中，最大宽度 1200px。
- **窄窗口**：窗口宽度小于 1024px 时隐藏顶部导航，恢复原来的手机版布局和底部导航。
- 所有原有功能和接口调用保持不变，没有修改后端接口。

### 8. Vite 前端（frontend/lexiang-web）

**新旧前端的关系**

| | 旧前端 `frontend/nginx-1.18.0/html/hmdp` | 新前端 `frontend/lexiang-web` |
| --- | --- | --- |
| 形式 | 10 个独立 HTML 页面，`<script>` 直接引入本地 `vue.global.js`、`element-plus.full.min.js`、`axios.min.js` | Vue3 + Vite + Vue Router 单页应用（SPA），依赖通过 npm 安装 |
| 页面 | 每个页面一个 HTML + 内联脚本 | 每个页面一个 `.vue` 单文件组件（`src/views/`），路由地址仍为 `/xxx.html` |
| 运行 | Nginx 8080 托管静态文件 | 开发：Vite dev server 5173；部署：`npm run build` 生成 `dist`，交给 Nginx 托管 |
| 接口 | `/api` 由 Nginx 去前缀后代理到 8081 | 开发/预览由 Vite 代理，部署由 Nginx 代理，规则相同 |

两套前端的页面、功能、接口调用、电脑版布局和手机版回退（<1024px）保持一致，后端接口没有改动。旧前端**保留不删**，可以继续单独使用。

**目录**

```
frontend/lexiang-web
├── index.html                 # SPA 入口（外层挂载点 #root）
├── vite.config.js             # /api 代理到 http://127.0.0.1:8081（去掉 /api 前缀）
├── nginx-dist.conf.example    # 用 Nginx 部署 dist 的配置示例
├── public/
│   ├── imgs/                  # 图片（页面中 /imgs/... 路径不变）
│   ├── favicon.ico
│   └── page-css/              # 原有 css 与图标字体，按页面原来的顺序动态加载
└── src/
    ├── main.js                # 创建应用，注册 Element Plus、$message、top-nav、foot-bar
    ├── App.vue                # <router-view>，:key="route.fullPath" 使参数变化时重新创建页面
    ├── router/index.js        # 10 个路由（/index.html、/login.html ...）及各页面样式表顺序
    ├── views/                 # 10 个页面组件：Index、Login、Login2、ShopList、ShopDetail、BlogDetail、BlogEdit、Info、InfoEdit、OtherInfo
    ├── components/            # TopNav.js（电脑版顶部导航）、FootBar.js（手机版底部导航）
    └── utils/                 # request.js（axios 与拦截器）、util.js、nav.js（go() 路由跳转）
```

**启动（需要 Node.js 20.19+ 或 22.12+）**

```bash
cd frontend/lexiang-web
npm install
npm run dev        # 开发服务器 http://localhost:5173
npm run build      # 生产构建，输出 dist/
npm run preview    # 本地预览 dist，http://localhost:4173
```

开发服务器和 preview 都会把 `/api` 去掉前缀后代理到 `http://127.0.0.1:8081`，所以需要先启动后端。

**用 Nginx 部署 dist**

参考 `frontend/lexiang-web/nginx-dist.conf.example`：

- `root` 指向 `dist` 目录；
- `location /` 使用 `try_files $uri $uri/ /index.html;`，history 模式下直接访问或刷新 `/shop-detail.html?id=1` 等地址也能返回页面；
- `location /api/` 去掉 `/api` 前缀后 `proxy_pass http://127.0.0.1:8081`。

**图片上传路径**

页面里的图片地址仍是 `/imgs/...`，对应 `dist/imgs`。如果后端把上传的图片写到旧前端的 `html/hmdp/imgs`，部署 Vite 前端时需要把
`SystemConstants.IMAGE_UPLOAD_DIR` 改成 `dist/imgs`，或者让 Nginx 把 `/imgs/` 指向上传目录，否则新上传的图片在 Vite 前端里看不到。

**迁移时的注意点**

- `TopNav`、`FootBar` 是带字符串 `template` 的组件对象，Vite 默认使用只含运行时的 Vue，所以在 `vite.config.js` 中把 `vue` 指向带模板编译器的 `vue/dist/vue.esm-bundler.js`。
- `$message` 使用 `element-plus` 的具名导出 `ElMessage`（默认导出对象上没有 `ElMessage`）。
- 每个页面原来 `<head>` 中引入的 css 及顺序不同，路由切换时按原顺序加载该页面的样式表，离开时移除。
- SPA 外层 `#root` 设置 `height: 100%`，保证内部 `#app` 的 `height: 100%` 与原来一致。
- axios 请求拦截器改为每次请求时读取 sessionStorage 中的 token（原来在脚本加载时读取一次），SPA 登录后不刷新页面也能带上 token。
