import axios from '../utils/request';
import util from '../utils/util';
import { go } from '../utils/nav';

// 电脑版顶部导航栏（替代手机版底部导航 foot-bar）
// 用法：<top-nav active="home"></top-nav>  active 可选 home / publish / me
export default {
  props: ['active'],
  template: `
  <div class="top-nav">
    <div class="top-nav-inner">
      <a class="top-logo" href="/index.html">
        <span class="top-logo-text">乐享生活</span>
      </a>
      <div class="top-city">杭州 <i class="el-icon-arrow-down"></i></div>
      <div class="top-search">
        <el-input v-model="keyword" placeholder="请输入商户名、地点" @keyup.enter="search">
          <template #prefix><i class="el-input__icon el-icon-search"></i></template>
        </el-input>
        <button class="top-search-btn" @click="search">搜索</button>
      </div>
      <div class="top-menu">
        <a class="top-menu-item" :class="{active: active === 'home'}" href="/index.html">首页</a>
        <a class="top-menu-item" :class="{active: active === 'publish'}" href="/blog-edit.html"><i class="el-icon-camera"></i> 发布笔记</a>
        <span class="top-menu-item disabled" title="暂未开放">消息</span>
        <a class="top-menu-item" :class="{active: active === 'me'}" href="/info.html">我的</a>
      </div>
      <div class="top-user">
        <a v-if="loggedIn" class="top-user-info" href="/info.html">
          <img :src="(user && user.icon) || '/imgs/icons/default-icon.png'" alt="">
          <span>{{user && user.nickName ? user.nickName : '我的主页'}}</span>
        </a>
        <a v-else class="top-login-btn" href="/login.html">登录 / 注册</a>
      </div>
    </div>
  </div>
  `,
  data() {
    return {
      keyword: '',
      loggedIn: false,
      user: null
    }
  },
  created() {
    // 沿用原有搜索参数：shop-list.html?keyword=xxx
    this.keyword = util.getUrlParam('keyword') || '';
    // 本地有 token 才查询当前用户；未登录时不请求 /user/me，避免被拦截器重定向到登录页
    this.loggedIn = !!sessionStorage.getItem('token');
    if (this.loggedIn) {
      axios.get('/user/me')
        .then(({data}) => {
          this.user = data;
        })
        .catch(() => {
          // 未登录或 token 失效：只显示登录入口，不跳转
        })
    }
  },
  methods: {
    search() {
      const k = (this.keyword || '').trim();
      if (!k) {
        return;
      }
      go('/shop-list.html?keyword=' + encodeURIComponent(k));
    }
  }
};
