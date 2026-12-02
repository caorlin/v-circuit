<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { AutoComplete } from 'ant-design-vue'
import { listBase } from '@/api/dictWireColorController'

/**
 * 线色录入：字典下拉 + 允许自由输入。
 *
 * <p>用 {@code AutoComplete} 而不是 {@code Select}：后端对未识别色码是「放行 + 告警」策略，
 * 因此必须允许录入字典里没有的写法，不能强迫用户只能从列表里选。
 * <p>字典按车型拉取，同车型的并发请求合并（表格里多个实例同时挂载只发一次）；
 * 但**不做跨页面缓存**——在线色配置页改完色再回到这里，必须立刻能看到新值，
 * 长期缓存会让人以为配置没生效。切换车型必须换 key，否则先开 A 车型再开 B 车型会拿到 A 的选项。
 * 拉取失败时降级为纯文本框，不阻断录入。
 *
 * @author zyj
 * @date 2026/9/16
 */
const props = withDefaults(
  defineProps<{ value?: string; placeholder?: string; vehicleModelId?: number | string }>(),
  {
    placeholder: '如 R、红色、Y/L',
  },
)

const emit = defineEmits<{
  (e: 'update:value', v: string): void
  (e: 'change', v: string): void
}>()

/** 进行中的请求：车型 key → Promise（0 表示通用模板，未传车型时的兜底） */
const inflight = new Map<string, Promise<API.DictWireColor[]>>()

function modelKey(modelId?: number | string): string {
  return modelId === undefined || modelId === null || modelId === '' ? '0' : String(modelId)
}

function loadDict(modelId?: number | string): Promise<API.DictWireColor[]> {
  const key = modelKey(modelId)
  const running = inflight.get(key)
  if (running) return running
  const task = listBase({ enabledOnly: true, vehicleModelId: key === '0' ? 0 : key })
    .then((res) => res?.data ?? [])
    .catch(() => [] as API.DictWireColor[])
    .finally(() => {
      inflight.delete(key)
    })
  inflight.set(key, task)
  return task
}

const colors = ref<API.DictWireColor[]>([])

watch(
  () => props.vehicleModelId,
  async (modelId) => {
    colors.value = await loadDict(modelId)
  },
  { immediate: true },
)

const options = computed(() =>
  colors.value
    .filter((c) => !!c.colorCode)
    .map((c) => ({
      value: c.colorCode as string,
      label: `${c.nameZh ?? c.colorCode} (${c.colorCode})`,
      cssHex: c.cssHex ?? '#333333',
    }))
)

const inner = computed({
  get: () => props.value ?? '',
  set: (v: string) => {
    emit('update:value', v ?? '')
    emit('change', v ?? '')
  },
})

/** 打编码或打中文名都能匹配到下拉项 */
function filterOption(input: string, option: any) {
  const s = (input ?? '').trim().toLowerCase()
  if (!s) return true
  return (
    String(option?.value ?? '')
      .toLowerCase()
      .includes(s) ||
    String(option?.label ?? '')
      .toLowerCase()
      .includes(s)
  )
}
</script>

<template>
  <AutoComplete
    v-model:value="inner"
    :options="options"
    :placeholder="placeholder"
    :filter-option="filterOption"
    allow-clear
  >
    <template #option="opt">
      <span style="display: inline-flex; align-items: center; gap: 6px">
        <span
          :style="{
            width: '10px',
            height: '10px',
            borderRadius: '2px',
            display: 'inline-block',
            border: '1px solid #d9d9d9',
            background: opt.cssHex || '#333333',
          }"
        />
        <span>{{ opt.label || opt.value }}</span>
      </span>
    </template>
  </AutoComplete>
</template>
