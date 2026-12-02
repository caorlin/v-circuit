<script setup lang="ts">
import { computed } from 'vue'
import { Button, Modal } from 'ant-design-vue'
import {
  GEN_STAGES,
  computeTaskProgress,
  type GenTask,
} from '@/stores/circuitGenerate'

const props = defineProps<{
  open: boolean
  task?: GenTask | null
}>()

const emit = defineEmits<{
  'update:open': [boolean]
  /** 关闭面板但任务继续（转为后台运行） */
  background: []
  /** 取消并丢弃任务 */
  cancel: []
  retry: []
  view: []
  /** 完成/失败后关闭 */
  close: []
}>()

const isRunning = computed(() => props.task?.status === 'running')
const isSuccess = computed(() => props.task?.status === 'success')
const isError = computed(() => props.task?.status === 'error')

function formatTime(sec: number) {
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

/**
 * 进度 = 已完成阶段 + 当前阶段的平滑估算（估算封顶，不伪造 100%）。
 * 只有真正收到 COMPLETE 事件（status === 'success'）才会走到 100。
 */
const progress = computed(() => (props.task ? computeTaskProgress(props.task) : 0))

/** 当前所处阶段名（终态时显示「生成完成」） */
const currentStageName = computed(() => {
  const task = props.task
  if (!task) return ''
  return GEN_STAGES[Math.min(task.stage, GEN_STAGES.length - 1)]
})

function stepState(index: number): 'done' | 'current' | 'error' | 'pending' {
  const task = props.task
  if (!task) return 'pending'
  if (task.status === 'error') {
    if (index < task.stage) return 'done'
    return index === task.stage ? 'error' : 'pending'
  }
  if (task.status === 'success') return 'done'
  if (index < task.stage) return 'done'
  return index === task.stage ? 'current' : 'pending'
}

/** 关闭行为：生成中关闭 = 转为后台运行，避免用户误以为任务被取消 */
function handleClose() {
  if (isRunning.value) {
    emit('background')
  } else {
    emit('close')
  }
}
</script>

<template>
  <Modal
    :open="open"
    :title="task ? `生成电路图：${task.diagramName}` : '生成电路图'"
    :mask-closable="false"
    width="520px"
    @update:open="(v: boolean) => emit('update:open', v)"
    @cancel="handleClose"
  >
    <div v-if="task" class="gen">
      <div class="gen__head">
        <p class="gen__title" :class="{
          'gen__title--success': isSuccess,
          'gen__title--error': isError,
        }">
          {{ isRunning ? '正在生成' : isSuccess ? '生成完成' : '生成失败' }}
        </p>
        <span class="gen__time">
          {{ isRunning ? '已用' : '用时' }} {{ formatTime(task.elapsed) }}
        </span>
      </div>

      <div class="gen__steps">
        <div
          v-for="(label, index) in GEN_STAGES"
          :key="label"
          class="gen__step"
          :class="`gen__step--${stepState(index)}`"
        >
          <span class="gen__dot">
            <svg
              v-if="stepState(index) === 'done'"
              width="10"
              height="10"
              viewBox="0 0 10 10"
            >
              <path
                d="M1.5 5.2L4 7.5L8.5 2.5"
                fill="none"
                stroke="#fff"
                stroke-width="1.6"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
            </svg>
            <span v-else-if="stepState(index) === 'error'" class="gen__bang">!</span>
          </span>
          <span>{{ label }}</span>
        </div>
      </div>

      <div class="gen__bar" :class="{ 'gen__bar--active': isRunning }">
        <i :style="{ width: `${progress}%` }" />
      </div>

      <p v-if="isRunning" class="gen__hint">
        当前阶段：{{ currentStageName }}（{{ progress }}%）。已用
        {{ formatTime(task.elapsed) }}，预计总共约 3-4 分钟。可以留在本页等待，也可以转为后台运行；生成完成后可在本面板直接查看电路图。
      </p>
      <p v-else-if="isSuccess" class="gen__hint gen__hint--plain">
        电路图已生成，可在列表中点击查看。
      </p>
      <div v-else class="gen__error">
        {{ task.error || '生成过程中出现异常，请稍后重试。' }}
      </div>
    </div>

    <template #footer>
      <div class="gen__actions">
        <template v-if="isRunning">
          <Button danger @click="emit('cancel')">取消生成</Button>
          <Button type="primary" @click="emit('background')">转为后台运行</Button>
        </template>
        <template v-else-if="isSuccess">
          <Button @click="emit('close')">关闭</Button>
          <Button type="primary" @click="emit('view')">查看电路图</Button>
        </template>
        <template v-else>
          <Button @click="emit('close')">关闭</Button>
          <Button type="primary" @click="emit('retry')">重试</Button>
        </template>
      </div>
    </template>
  </Modal>
</template>

<style scoped>
.gen__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.gen__title {
  margin: 0;
  font-size: 15px;
  font-weight: 500;
  color: var(--vc-text);
}

.gen__title--success {
  color: var(--vc-success);
}

.gen__title--error {
  color: var(--vc-error);
}

.gen__time {
  font-size: 13px;
  color: var(--vc-text-muted);
  font-variant-numeric: tabular-nums;
}

.gen__steps {
  display: flex;
  flex-direction: column;
  gap: 11px;
  margin-top: 1.25rem;
}

.gen__step {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: var(--vc-text-muted);
}

.gen__step--done {
  color: var(--vc-text);
}

.gen__step--current {
  color: var(--vc-primary);
}

.gen__step--error {
  color: var(--vc-error);
}

.gen__dot {
  width: 18px;
  height: 18px;
  border-radius: 50%;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1.5px solid var(--vc-border-strong);
}

.gen__step--done .gen__dot {
  background: var(--vc-success);
  border-color: transparent;
}

.gen__step--current .gen__dot {
  background: var(--vc-primary);
  border-color: transparent;
  animation: genPulse 1.6s ease-in-out infinite;
}

.gen__step--error .gen__dot {
  background: var(--vc-error);
  border-color: transparent;
}

.gen__bang {
  color: #fff;
  font-size: 12px;
  line-height: 1;
}

.gen__bar {
  height: 6px;
  border-radius: 999px;
  background: var(--vc-bg-panel-2);
  overflow: hidden;
  margin-top: 1.25rem;
}

.gen__bar i {
  display: block;
  height: 100%;
  background: var(--vc-primary);
  transition: width 0.4s ease;
}

.gen__hint {
  font-size: 12px;
  color: var(--vc-text-muted);
  margin: 0.75rem 0 0;
  line-height: 1.6;
}

.gen__hint--plain {
  font-size: 13px;
}

.gen__error {
  background: rgba(220, 38, 38, 0.08);
  border-radius: 8px;
  padding: 0.75rem 1rem;
  margin-top: 1rem;
  font-size: 12px;
  color: var(--vc-error);
  line-height: 1.6;
}

.gen__actions {
  display: flex;
  gap: 8px;
  justify-content: flex-end;
}

/* 运行中的进度条叠加流动条纹：估算值会趋缓，用动效表达「仍在工作」 */
@media (prefers-reduced-motion: no-preference) {
  .gen__bar--active i {
    background-image: linear-gradient(
      90deg,
      rgba(255, 255, 255, 0) 0%,
      rgba(255, 255, 255, 0.38) 50%,
      rgba(255, 255, 255, 0) 100%
    );
    background-size: 44px 100%;
    animation: genStripe 1.2s linear infinite;
  }

  @keyframes genStripe {
    from {
      background-position: 0 0;
    }
    to {
      background-position: 44px 0;
    }
  }
}

@media (prefers-reduced-motion: no-preference) {
  @keyframes genPulse {
    0%,
    100% {
      opacity: 1;
    }
    50% {
      opacity: 0.4;
    }
  }
}
</style>
