// 原 js/common.js 中的 axios 配置与拦截器
import axios from 'axios';
import { go } from './nav';

// let commonURL = "http://192.168.50.115:8081";
let commonURL = "/api";
// 设置后台服务地址
axios.defaults.baseURL = commonURL;
axios.defaults.timeout = 2000;
// request拦截器，将用户token放入头中
// 原写法在脚本加载时读取一次 token；SPA 中登录后不刷新页面，所以改为每次请求时读取，保证登录后立即带上 token
axios.interceptors.request.use(
  config => {
    const token = sessionStorage.getItem("token");
    if(token) config.headers['authorization'] = token
    return config
  },
  error => {
    console.log(error)
    return Promise.reject(error)
  }
)
axios.interceptors.response.use(function (response) {
  // 判断执行结果
  if (!response.data.success) {
    return Promise.reject(response.data.errorMsg)
  }
  return response.data;
}, function (error) {
  // 一般是服务端异常或者网络异常
  console.log(error)
  if(error.response && error.response.status == 401){
    // 未登录，跳转
    setTimeout(() => {
      go("/login.html")
    }, 200);
    return Promise.reject("请先登录");
  }
  return Promise.reject("服务器异常");
});
axios.defaults.paramsSerializer = function(params) {
  let p = "";
  Object.keys(params).forEach(k => {
    if(params[k]){
      p = p + "&" + k + "=" + params[k]
    }
  })
  return p;
}

export { commonURL };
export default axios;
