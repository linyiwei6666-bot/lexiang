<template>
  <!-- 每个页面组件的根元素都是原来的 <div id="app">，desktop.css 等样式依赖 #app -->
  <router-view v-slot="{ Component, route }">
    <component :is="Component" :key="route.fullPath" />
  </router-view>
</template>
