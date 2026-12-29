<template>
  <div class="app">
    <header>
      <h1>Whiteboard Pong</h1>
      <div class="status" :class="{ connected }">
        {{ connected ? '● Connected' : '○ Connecting…' }}
      </div>
      <Lobby :room-id="roomId" @join="joinRoom" />
      <div v-if="tunnelEnabled && !inTunnel" class="tunnel-switch">
        <button ref="tunnelButton" class="btn-tunnel" :aria-disabled="!canSwitchTunnel" :aria-busy="tunnelPending"
                @click="tunnelSwitch.open(canSwitchTunnel)">
          <Box :size="17" /> 3D Tunnel
        </button>
        <span v-if="tunnelPending" role="status">Switching to 3D Tunnel...</span>
        <span v-else-if="tunnelError" role="status">{{ tunnelErrorLabel(tunnelError) }}</span>
        <button v-if="tunnelError && tunnelError !== 'TUNNEL_DISABLED'" :disabled="!canSwitchTunnel"
                @click="tunnelSwitch.open(canSwitchTunnel)">
          {{ tunnelError === 'ROOM_NOT_IDLE' ? 'Reset and switch' : 'Retry' }}
        </button>
      </div>
    </header>

    <main>
      <TunnelCanvas v-if="inTunnel" :state="tunnelState" :connected="connected" :side="currentSide" :view-epoch="viewEpoch"
                    @target="targetTunnel" @serve="send('TUNNEL_SERVE')" @reset="resetTunnelMatch"
                    @replay="send('TUNNEL_REPLAY')" @live="send('TUNNEL_LIVE')" />
      <GameCanvas v-else ref="gameCanvas" :timeshift-active="isRewinding" :eraser-mode="eraserMode" :view-epoch="viewEpoch"
                  @paddle-move="movePaddleIfLive" />
    </main>
    <span v-if="inTunnel && tunnelOperationError" role="status">{{ tunnelErrorLabel(tunnelOperationError) }}</span>

    <div v-if="!inTunnel" class="timeshift-bar" :class="{ rewinding: isRewinding }">
      <div class="ts-meta">
        <span class="ts-badge" :class="{ rewinding: isRewinding }">
          {{ sliderStatusLabel }}
        </span>
        <span class="ts-hint">Drag or use [ ] / ← →, Enter branches</span>
      </div>

      <input
        type="range"
        class="ts-slider"
        min="0"
        :max="MAX_HISTORY_S"
        step="0.25"
        :value="sliderOffset"
        :style="sliderStyle"
        @mousedown="onSliderGrab"
        @touchstart.prevent="onSliderGrab"
        @input="onSliderMove"
        @mouseup="onSliderDrop"
        @touchend="onSliderDrop"
        @mouseleave="onSliderLeave"
      />

      <div class="ts-ticks">
        <span>now</span>
        <span>{{ Math.round(MAX_HISTORY_S / 2) }}s ago</span>
        <span>{{ MAX_HISTORY_S }}s ago</span>
      </div>

      <div v-if="isRewinding" class="ts-actions">
        <button class="btn-travel" @click="commitTimeTravel">Change Future</button>
        <button class="btn-live" @click="goLive">Go Live</button>
      </div>
    </div>

    <footer v-if="!inTunnel">
      <button v-if="captureEnabledRef" class="btn-capture" :disabled="capturing" title="Capture paddle diagnostics" @click="capture">
        <Bug :size="17" /> {{ capturing ? 'Capturing...' : 'Capture' }}
      </button>
      <span v-if="captureStatus" role="status">{{ captureStatus }}</span>
      <button @click="togglePause">{{ gameState?.paused ? 'Resume' : 'Pause' }}</button>
      <button @click="resetMatch">Reset</button>
      <button class="btn-clear" @click="clearMatchLines">Clear Lines</button>
      <button class="btn-eraser" :class="{ active: eraserMode }" @click="toggleEraserMode">
        {{ eraserMode ? '✏️ Eraser ON' : '✏️ Eraser' }}
      </button>
      <button class="btn-workshop" @click="workshopOpen = true">🔧 Workshop</button>
      <button class="btn-combinations" :disabled="!connected || isRewinding" @click="combinationsOpen = true">
        <Route :size="17" /> Combinations
      </button>
      <button class="btn-turbo" :disabled="!turboReady || isRewinding" @click="activateTurbo">
        Turbo {{ turboLabel }}
      </button>
      <div class="turbo-meter" :class="ownTurbo?.status ?? 'charging'">
        <span :style="turboFillStyle"></span>
      </div>
      <span v-if="gameState">{{ gameState.score.playerA }} – {{ gameState.score.playerB }}</span>
      <span class="hotkeys">Space pause · R reset · E eraser · right-click erase · Esc live</span>
    </footer>

    <WorkshopModal
      v-if="!inTunnel && workshopOpen"
      :room-id="roomId"
      :line-count="gameState?.lines?.length ?? 0"
      :game-lines="gameState?.lines ?? []"
      @close="workshopOpen = false"
    />
    <CombinationsModal v-if="!inTunnel && combinationsOpen" @close="combinationsOpen = false" />
    <dialog v-if="tunnelConfirming" ref="tunnelDialog" class="tunnel-confirm"
            aria-labelledby="tunnel-confirm-title" aria-describedby="tunnel-confirm-message"
            @cancel.prevent="tunnelSwitch.cancel()" @click.self="tunnelSwitch.cancel()" @keydown.tab.prevent="tabTunnelDialog">
      <div class="tunnel-confirm-content">
        <h2 id="tunnel-confirm-title">Switch to 3D Tunnel?</h2>
        <p id="tunnel-confirm-message">Confirming replaces the current 2D match with a new 3D Tunnel match for everyone in this room.</p>
        <div class="tunnel-confirm-actions">
          <button ref="cancelTunnelButton" type="button" autofocus @click="tunnelSwitch.cancel()">Cancel</button>
          <button ref="confirmTunnelButton" type="button" @click="tunnelSwitch.confirm()">Confirm</button>
        </div>
      </div>
    </dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted, watch } from 'vue';
import GameCanvas from './components/GameCanvas.vue';
import TunnelCanvas from './components/TunnelCanvas.vue';
import Lobby from './components/Lobby.vue';
import WorkshopModal from './components/WorkshopModal.vue';
import CombinationsModal from './components/CombinationsModal.vue';
import { Box, Bug, Route } from '@lucide/vue';
import {
  captureClientConfig, captureEnabledRef, setSocketRoom, tunnelEnabled, tunnelOperationError, tunnelState, tunnelSwitch, useGameSocket,
} from './composables/useGameSocket';
import { captureDossier } from './diagnostics/captureDossier';
import { useRoomStore } from './stores/roomStore';
import { arenaSpace } from './stores/arenaView';
import type { TunnelTarget } from './tunnel/draw';
import { tunnelErrorLabel } from './tunnel/switch';

const MAX_HISTORY_S = 15;
const gameCanvas = ref<InstanceType<typeof GameCanvas> | null>(null);
const capturing = ref(false);
const captureStatus = ref('');

async function capture() {
  if (capturing.value) return;
  capturing.value = true;
  captureStatus.value = '';
  try {
    const screenshot = gameCanvas.value?.screenshot() ?? Promise.resolve(null);
    const context = captureContext();
    const result = await captureDossier(context.roomId, context.side, screenshot, {
      connected: connected.value, rewinding: isRewinding.value, offsetSeconds: sliderOffset.value,
      clientConfig: { ...captureClientConfig }, pixelRatio: window.devicePixelRatio,
    }, context.token);
    const url = URL.createObjectURL(result.blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `paddle-capture-${Date.now()}.zip`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    captureStatus.value = result.partial ? 'Partial dossier downloaded' : 'Dossier downloaded';
  } catch {
    captureStatus.value = 'Capture failed. Please retry.';
  } finally {
    capturing.value = false;
  }
}

const {
  gameState, connected,
  movePaddle, activateTurbo, togglePause, reset, clearLines,
  timeshift, resume, commitTimeshift, turboState, currentSide, captureContext, send,
} = useGameSocket();
const { roomId, joinRoom: setRoom } = useRoomStore();
const viewEpoch = ref(0);
const inTunnel = computed(() => tunnelState.value !== null);
watch([roomId, inTunnel], arenaSpace.cancel);
const { confirming: tunnelConfirming, pending: tunnelPending, error: tunnelError } = tunnelSwitch;
const canSwitchTunnel = computed(() => connected.value && !isRewinding.value && !tunnelPending.value
  && tunnelError.value !== 'TUNNEL_DISABLED');
const tunnelButton = ref<HTMLButtonElement | null>(null);
const tunnelDialog = ref<HTMLDialogElement | null>(null);
const cancelTunnelButton = ref<HTMLButtonElement | null>(null);
const confirmTunnelButton = ref<HTMLButtonElement | null>(null);

watch(tunnelConfirming, open => {
  if (open) tunnelDialog.value?.showModal();
  else tunnelButton.value?.focus();
}, { flush: 'post' });

function tabTunnelDialog() {
  const next = document.activeElement === cancelTunnelButton.value ? confirmTunnelButton : cancelTunnelButton;
  next.value?.focus();
}

function targetTunnel(target: TunnelTarget) {
  send('TUNNEL_TARGET', { x: target.x.toString(), y: target.y.toString() });
}

function joinRoom(nextRoomId: string): void {
  combinationsOpen.value = false;
  setRoom(nextRoomId);
  setSocketRoom(nextRoomId);
  goLive();
}

watch(roomId, () => { viewEpoch.value++; });

function resetMatch() {
  if (reset()) viewEpoch.value++;
}

function clearMatchLines() {
  clearLines();
  viewEpoch.value++;
}

function resetTunnelMatch() {
  if (send('TUNNEL_RESET')) viewEpoch.value++;
}

const sliderOffset = ref(0);
const isRewinding  = ref(false);
const eraserMode   = ref(false);

function toggleEraserMode() {
  eraserMode.value = !eraserMode.value;
}

const offsetLabel = computed(() => {
  const s = sliderOffset.value;
  return s === 0 ? 'now' : `${s.toFixed(2)} s ago`;
});

const sliderStatusLabel = computed(() => {
  if (isRewinding.value) return `⏪  ${offsetLabel.value}`;
  return gameState.value?.paused ? '⏸ PAUSED' : '🔴 LIVE';
});

const sliderStyle = computed(() => ({
  '--pct': `${(sliderOffset.value / MAX_HISTORY_S) * 100}%`,
}));

const ownTurbo = computed(() => turboState.value.states.find((state) => state.side === currentSide) ?? null);

const turboReady = computed(() => ownTurbo.value?.status === 'ready');

const turboLabel = computed(() => {
  const state = ownTurbo.value;
  if (!state) return '0%';
  if (state.status === 'active') return `${Math.ceil(state.activeMs / 1000)}s`;
  if (state.status === 'cooldown') return `${Math.ceil(state.cooldownMs / 1000)}s`;
  return `${Math.round(state.charge)}%`;
});

const turboFillStyle = computed(() => ({
  width: `${Math.max(0, Math.min(100, ownTurbo.value?.charge ?? 0))}%`,
}));

function setSliderOffset(offset: number) {
  const next = Math.max(0, Math.min(MAX_HISTORY_S, offset));
  sliderOffset.value = next;
  if (next === 0) {
    goLive();
    return;
  }
  isRewinding.value = true;
  timeshift(next);
}

function onSliderGrab() {
  isRewinding.value = true;
}

function onSliderMove(e: Event) {
  setSliderOffset(parseFloat((e.target as HTMLInputElement).value));
}

function onSliderDrop() {
  if (sliderOffset.value === 0) { goLive(); return; }
}

function onSliderLeave() {
  if (sliderOffset.value === 0) goLive();
}

function goLive() {
  isRewinding.value  = false;
  sliderOffset.value = 0;
  resume();
}

function commitTimeTravel() {
  const offset = sliderOffset.value;
  if (offset <= 0) { goLive(); return; }
  isRewinding.value = false;
  sliderOffset.value = 0;
  commitTimeshift(offset);
}

function movePaddleIfLive(y: number) {
  if (!isRewinding.value) movePaddle(y);
}

function canUseGameHotkey(e: KeyboardEvent) {
  if (combinationsOpen.value || workshopOpen.value || tunnelConfirming.value) return false;
  if (e.ctrlKey || e.metaKey || e.altKey || e.defaultPrevented) return false;
  const target = e.target instanceof Element ? e.target : null;
  return !target?.closest('button, input, textarea, select, a[href], summary, [contenteditable], [role="button"], .arena-toolbar');
}

function handleHotkey(e: KeyboardEvent) {
  if (!canUseGameHotkey(e)) return;
  if (e.code === 'Space' || e.key === ' ') {
    e.preventDefault();
    arenaSpace.press(e.repeat);
    return;
  }
  if (inTunnel.value) return;

  switch (e.key) {
    case 'p':
    case 'P':
      e.preventDefault();
      togglePause();
      break;
    case 'b':
    case 'B':
      if (turboReady.value && !isRewinding.value) {
        e.preventDefault();
        activateTurbo();
      }
      break;
    case 'r':
    case 'R':
      e.preventDefault();
      resetMatch();
      goLive();
      break;
    case 'ArrowLeft':
    case '[':
      e.preventDefault();
      setSliderOffset(sliderOffset.value + 0.25);
      break;
    case 'ArrowRight':
    case ']':
      e.preventDefault();
      setSliderOffset(sliderOffset.value - 0.25);
      break;
    case 'Home':
    case 'Escape':
      if (isRewinding.value || sliderOffset.value !== 0) {
        e.preventDefault();
        goLive();
      }
      break;
    case 'Enter':
      if (isRewinding.value) {
        e.preventDefault();
        commitTimeTravel();
      }
      break;
    case 'e':
    case 'E':
      e.preventDefault();
      toggleEraserMode();
      break;
  }
}

function releaseSpace(e: KeyboardEvent) {
  if (e.code !== 'Space' && e.key !== ' ') return;
  if (arenaSpace.release() && !inTunnel.value && canUseGameHotkey(e)) togglePause();
}

onMounted(() => {
  window.addEventListener('keydown', handleHotkey);
  window.addEventListener('keyup', releaseSpace);
  window.addEventListener('blur', arenaSpace.cancel);
});

onUnmounted(() => {
  window.removeEventListener('keydown', handleHotkey);
  window.removeEventListener('keyup', releaseSpace);
  window.removeEventListener('blur', arenaSpace.cancel);
  if (isRewinding.value) resume();
});

const workshopOpen = ref(false);
const combinationsOpen = ref(false);
</script>

<style>
*, *::before, *::after { box-sizing: border-box; margin: 0; padding: 0; }

body {
  background: #0d0d1a;
  color: #fff;
  font-family: monospace;
  display: flex;
  justify-content: center;
  align-items: flex-start;
  min-height: 100vh;
  padding: 16px 8px;
}

.app {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14px;
  width: 100%;
  max-width: 820px;
}

header { display: flex; gap: 16px; align-items: center; }
#app { width: 100%; min-width: 0; max-width: 820px; }
header:has(.btn-tunnel), .app:has(.tunnel) header { flex-wrap: wrap; justify-content: center; }
.btn-tunnel { display: inline-flex; gap: 6px; align-items: center; border-color: #4ecca3; }
.tunnel-switch { display: flex; flex-wrap: wrap; align-items: center; justify-content: center; gap: 8px; }
.btn-tunnel[aria-disabled='true'] { opacity: 0.55; cursor: not-allowed; }
.tunnel-confirm {
  margin: auto;
  width: min(440px, calc(100% - 32px));
  max-height: calc(100% - 32px);
  color: #fff;
  background: #202329;
  border: 1px solid #4a505b;
  border-radius: 8px;
}
.tunnel-confirm::backdrop { background: #000a; }
.tunnel-confirm-content { display: grid; gap: 14px; padding: 18px; }
.tunnel-confirm h2 { font-size: 1.125rem; }
.tunnel-confirm p { line-height: 1.5; }
.tunnel-confirm-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 8px; }
.tunnel-confirm-actions button { min-height: 44px; }
.tunnel-confirm-actions button:focus-visible { outline: 2px solid #64d9b0; outline-offset: 3px; }
.app > main { width: min(100%, 800px); }
h1 { font-size: 1.5rem; letter-spacing: 2px; }

.status { font-size: 0.85rem; color: #e94560; }
.status.connected { color: #4ecca3; }

canvas {
  display: block;
  max-width: 100%;
  height: auto;
  border: 1px solid rgba(255,255,255,0.1);
  border-radius: 4px;
  cursor: none;
  touch-action: none;
}

button {
  background: #0f3460;
  color: #fff;
  border: 1px solid #e94560;
  padding: 8px 20px;
  cursor: pointer;
  font-family: monospace;
  font-size: 0.9rem;
  border-radius: 4px;
  transition: background 0.2s;
}
button:hover { background: #e94560; }

.btn-clear        { border-color: #f0a500; }
.btn-clear:hover  { background: #f0a500; color: #000; }

.btn-workshop       { border-color: #4ecca3; }
.btn-combinations { display: inline-flex; align-items: center; gap: 7px; border-color: #64d9b0; }
.btn-capture { display: inline-flex; align-items: center; gap: 7px; border-color: #64d9b0; }
.btn-workshop:hover { background: #4ecca3; color: #000; }

.btn-eraser         { border-color: #b388ff; }
.btn-eraser:hover   { background: #b388ff; color: #000; }
.btn-eraser.active  { background: #b388ff; color: #000; }

.btn-turbo { border-color: #30d5ff; }
.btn-turbo:hover:not(:disabled) { background: #30d5ff; color: #000; }
.btn-turbo:disabled { opacity: 0.45; cursor: not-allowed; }

.turbo-meter {
  width: 92px;
  height: 10px;
  border: 1px solid rgba(48, 213, 255, 0.7);
  border-radius: 4px;
  overflow: hidden;
  background: rgba(255,255,255,0.08);
}

.turbo-meter span {
  display: block;
  height: 100%;
  background: #30d5ff;
  transition: width 0.16s linear, background 0.16s linear;
}

.turbo-meter.ready span { background: #4ecca3; }
.turbo-meter.active span { background: #ffffff; }
.turbo-meter.cooldown span { background: #e94560; }

footer {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
  justify-content: center;
}

.workshop-msg { font-size: 0.85rem; color: #4ecca3; }
.hotkeys { font-size: 0.72rem; color: rgba(255,255,255,0.38); }

.timeshift-bar {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 10px 14px 8px;
  background: rgba(255,255,255,0.03);
  border: 1px solid rgba(255,255,255,0.07);
  border-radius: 8px;
  transition: border-color 0.25s, background 0.25s;
}
.timeshift-bar.rewinding {
  background: rgba(233, 69, 96, 0.07);
  border-color: rgba(233, 69, 96, 0.55);
}

.ts-meta { display: flex; justify-content: space-between; align-items: center; }

.ts-badge {
  font-size: 0.78rem;
  font-weight: 700;
  color: #4ecca3;
  letter-spacing: 0.04em;
  transition: color 0.2s;
  min-width: 90px;
}
.ts-badge.rewinding { color: #e94560; }

.ts-hint { font-size: 0.70rem; color: rgba(255,255,255,0.28); }

.ts-slider {
  width: 100%;
  -webkit-appearance: none;
  appearance: none;
  height: 4px;
  border-radius: 2px;
  outline: none;
  cursor: pointer;
  background: linear-gradient(
    to right,
    #e94560 0%,
    #e94560 var(--pct, 0%),
    rgba(255,255,255,0.14) var(--pct, 0%),
    rgba(255,255,255,0.14) 100%
  );
}
.ts-slider::-webkit-slider-thumb {
  -webkit-appearance: none;
  width: 16px; height: 16px;
  border-radius: 50%;
  background: #e94560;
  border: 2px solid #fff;
  cursor: grab;
  transition: transform 0.12s, box-shadow 0.12s;
}
.ts-slider:active::-webkit-slider-thumb {
  cursor: grabbing;
  transform: scale(1.35);
  box-shadow: 0 0 0 4px rgba(233, 69, 96, 0.3);
}
.ts-slider::-moz-range-thumb {
  width: 14px; height: 14px;
  border-radius: 50%;
  background: #e94560;
  border: 2px solid #fff;
  cursor: grab;
}

.ts-ticks {
  display: flex;
  justify-content: space-between;
  font-size: 0.66rem;
  color: rgba(255,255,255,0.25);
  user-select: none;
}

.ts-actions {
  display: flex;
  gap: 8px;
  justify-content: flex-end;
  flex-wrap: wrap;
  margin-top: 4px;
}

.btn-travel {
  border-color: #e94560;
  background: #e94560;
}

.btn-live {
  border-color: rgba(255,255,255,0.35);
  background: transparent;
}

</style>
