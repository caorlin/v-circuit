<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Button, Form, Input, message } from 'ant-design-vue'
import { LockOutlined, UserOutlined } from '@ant-design/icons-vue'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const formState = reactive<API.UserLoginRequest>({
  username: '',
  password: '',
})

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' as const }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' as const }],
}

const loading = ref(false)

async function handleSubmit() {
  loading.value = true
  try {
    await userStore.login({ ...formState })
    message.success('登录成功')
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    router.push(redirect)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '登录失败，请稍后重试')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <!-- 汽车电子风格背景：深色电路底板 + 流动信号 -->
    <div class="login-bg" aria-hidden="true">
      <div class="login-bg__grid" />
      <svg
        class="login-bg__circuit"
        viewBox="0 0 1440 900"
        preserveAspectRatio="xMidYMid slice"
      >
        <!-- 静态线束走线（暗色） -->
        <g class="login-bg__trace" fill="none" stroke-width="2">
          <path d="M0 210 H360 V360 H720 V220 H1100 V420 H1440" />
          <path d="M0 690 H300 V540 H640 V680 H980 V520 H1440" />
          <path d="M0 130 H500 V470 H900 V300 H1440" />
          <path d="M1440 820 H1000 V600 H600 V760 H200 V900" />
        </g>
        <!-- 流动信号（高亮，沿走线移动） -->
        <g class="login-bg__signal" fill="none" stroke-width="2.5">
          <path d="M0 210 H360 V360 H720 V220 H1100 V420 H1440" />
          <path d="M0 690 H300 V540 H640 V680 H980 V520 H1440" />
          <path d="M0 130 H500 V470 H900 V300 H1440" />
          <path d="M1440 820 H1000 V600 H600 V760 H200 V900" />
        </g>
        <!-- 焊盘节点脉冲 -->
        <g class="login-bg__nodes">
          <circle cx="360" cy="360" r="4" />
          <circle cx="720" cy="220" r="4" />
          <circle cx="1100" cy="420" r="4" />
          <circle cx="300" cy="540" r="4" />
          <circle cx="640" cy="680" r="4" />
          <circle cx="980" cy="520" r="4" />
          <circle cx="500" cy="470" r="4" />
          <circle cx="900" cy="300" r="4" />
          <circle cx="1000" cy="600" r="4" />
          <circle cx="600" cy="760" r="4" />
        </g>
      </svg>
      <div class="login-bg__glow login-bg__glow--red" />
      <div class="login-bg__glow login-bg__glow--blue" />
    </div>

    <div class="login-card">
      <div class="login-card__accent" />
      <div class="login-card__header">
        <div class="login-card__logo-wrap">
          <img class="login-card__logo" src="/logo.png" alt="logo" />
        </div>
        <h1 class="login-card__title">V-Circuit</h1>
        <p class="login-card__subtitle">汽车电子电路开发平台 · 欢迎登录</p>
      </div>

      <Form :model="formState" layout="vertical" @finish="handleSubmit">
        <Form.Item name="username" :rules="rules.username">
          <Input
            v-model:value="formState.username"
            size="large"
            placeholder="请输入用户名"
            autocomplete="username"
          >
            <template #prefix>
              <UserOutlined />
            </template>
          </Input>
        </Form.Item>

        <Form.Item name="password" :rules="rules.password">
          <Input.Password
            v-model:value="formState.password"
            size="large"
            placeholder="请输入密码"
            autocomplete="current-password"
          >
            <template #prefix>
              <LockOutlined />
            </template>
          </Input.Password>
        </Form.Item>

        <Button type="primary" size="large" block html-type="submit" :loading="loading">
          登 录
        </Button>
      </Form>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px;
  overflow: hidden;
  background:
    radial-gradient(1200px 600px at 12% -8%, rgba(37, 99, 235, 0.18) 0%, transparent 55%),
    radial-gradient(1000px 520px at 92% 108%, rgba(220, 38, 38, 0.12) 0%, transparent 55%),
    linear-gradient(160deg, #08111f 0%, #0d1c34 48%, #0a1730 100%);
}

/* ---------------- 背景装饰层 ---------------- */
.login-bg {
  position: absolute;
  inset: 0;
  z-index: 0;
  pointer-events: none;
}

.login-bg__grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(120, 160, 220, 0.07) 1px, transparent 1px),
    linear-gradient(90deg, rgba(120, 160, 220, 0.07) 1px, transparent 1px);
  background-size: 36px 36px;
  mask-image: radial-gradient(120% 120% at 50% 40%, #000 35%, transparent 100%);
}

.login-bg__circuit {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0.9;
}

.login-bg__trace path {
  stroke: rgba(96, 140, 220, 0.22);
}

.login-bg__signal path {
  stroke: #5b8def;
  stroke-linecap: round;
  stroke-dasharray: 14 260;
  stroke-dashoffset: 274;
  filter: drop-shadow(0 0 4px rgba(91, 142, 239, 0.8));
  animation: signal-flow 3.4s linear infinite;
}

.login-bg__signal path:nth-child(2) {
  stroke: #ff6b6b;
  filter: drop-shadow(0 0 4px rgba(255, 107, 107, 0.75));
  animation-duration: 4.2s;
  animation-delay: -1.1s;
}

.login-bg__signal path:nth-child(3) {
  stroke: #58c4ff;
  animation-duration: 3.8s;
  animation-delay: -2.2s;
}

.login-bg__signal path:nth-child(4) {
  stroke: #ff8a5b;
  filter: drop-shadow(0 0 4px rgba(255, 138, 91, 0.7));
  animation-duration: 4.6s;
  animation-delay: -0.6s;
}

@keyframes signal-flow {
  to {
    stroke-dashoffset: -274;
  }
}

.login-bg__nodes circle {
  fill: #7fb0ff;
  opacity: 0.55;
  transform-box: fill-box;
  transform-origin: center;
  animation: node-pulse 2.8s ease-in-out infinite;
}

.login-bg__nodes circle:nth-child(2n) {
  fill: #ff7a7a;
  animation-delay: -1.4s;
}

@keyframes node-pulse {
  0%,
  100% {
    opacity: 0.35;
    transform: scale(0.7);
  }
  50% {
    opacity: 1;
    transform: scale(1.25);
  }
}

.login-bg__glow {
  position: absolute;
  width: 460px;
  height: 460px;
  border-radius: 50%;
  filter: blur(70px);
  opacity: 0.5;
}

.login-bg__glow--red {
  top: -120px;
  right: -80px;
  background: radial-gradient(circle, rgba(220, 38, 38, 0.45) 0%, transparent 70%);
}

.login-bg__glow--blue {
  bottom: -140px;
  left: -100px;
  background: radial-gradient(circle, rgba(37, 99, 235, 0.5) 0%, transparent 70%);
}

/* ---------------- 登录卡片（深色毛玻璃） ---------------- */
.login-card {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 400px;
  padding: 40px 36px 36px;
  background: rgba(12, 24, 45, 0.72);
  border: 1px solid rgba(120, 165, 240, 0.28);
  border-radius: 14px;
  box-shadow:
    0 0 0 1px rgba(120, 165, 240, 0.08),
    0 24px 60px rgba(0, 0, 0, 0.5);
  backdrop-filter: blur(14px);
  -webkit-backdrop-filter: blur(14px);
  overflow: hidden;
}

.login-card__accent {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 4px;
  background: linear-gradient(90deg, var(--vc-wire-red) 0%, #ff8a5b 50%, var(--vc-wire-blue) 100%);
}

.login-card__header {
  margin-bottom: 28px;
  text-align: center;
}

.login-card__logo-wrap {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 60px;
  height: 60px;
  padding: 8px;
  margin-bottom: 12px;
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.16);
  border-radius: 14px;
}

.login-card__logo {
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.login-card__title {
  margin: 12px 0 4px;
  color: #eaf2ff;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 1px;
}

.login-card__subtitle {
  margin: 0;
  color: rgba(234, 242, 255, 0.6);
  font-size: 14px;
}

.login-card :deep(.ant-form-item-label > label) {
  color: rgba(234, 242, 255, 0.7);
}

/* 输入框深色适配 */
.login-card :deep(.ant-input),
.login-card :deep(.ant-input-password) {
  background: rgba(255, 255, 255, 0.06);
  border-color: rgba(255, 255, 255, 0.16);
  color: #eaf2ff;
}

.login-card :deep(.ant-input-affix-wrapper) {
  background: rgba(255, 255, 255, 0.06);
  border-color: rgba(255, 255, 255, 0.16);
}

.login-card :deep(.ant-input-affix-wrapper .ant-input) {
  background: transparent;
  border: none;
  color: #eaf2ff;
}

.login-card :deep(.ant-input::placeholder),
.login-card :deep(.ant-input-password input::placeholder) {
  color: rgba(234, 242, 255, 0.4);
}

.login-card :deep(.ant-input-prefix) {
  color: rgba(234, 242, 255, 0.55);
}

.login-card :deep(.ant-input-affix-wrapper-focused),
.login-card :deep(.ant-input-affix-wrapper:focus-within),
.login-card :deep(.ant-input:focus),
.login-card :deep(.ant-input-focused) {
  border-color: var(--vc-wire-blue);
  box-shadow: 0 0 0 2px rgba(37, 99, 235, 0.25);
}

/* 尊重减少动效偏好 */
@media (prefers-reduced-motion: reduce) {
  .login-bg__signal path,
  .login-bg__nodes circle {
    animation: none;
  }
}
</style>
