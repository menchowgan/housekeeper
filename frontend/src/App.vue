<script setup lang="ts">
import { onMounted, ref } from "vue";

const status = ref("正在连接后端…");
onMounted(async () => {
  try {
    const response = await fetch("/api/health/liveness");
    if (!response.ok || (await response.json()).status !== "UP")
      throw new Error();
    status.value = "后端已连接";
  } catch {
    status.value = "后端未连接，请检查服务后刷新";
  }
});
</script>

<template>
  <main>
    <strong>HOUSEKEEPER</strong>
    <h1>家庭物品管理</h1>
    <p role="status">{{ status }}</p>
  </main>
</template>

<style>
body {
  margin: 0;
  background: #f5f6ef;
  color: #183f34;
  font-family: system-ui, sans-serif;
}
main {
  margin: 20vh auto;
  width: min(86%, 640px);
}
strong {
  letter-spacing: 0.16em;
  color: #497764;
}
h1 {
  font-size: clamp(2rem, 7vw, 4rem);
  margin: 0.3em 0;
}
</style>
