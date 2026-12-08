import { computed, ref } from 'vue';

const currentRoomId = ref(roomFromLocation());

export function useRoomStore() {
  const roomId = computed(() => currentRoomId.value);

  function joinRoom(nextRoomId: string): void {
    const normalized = nextRoomId.trim() || 'default';
    currentRoomId.value = normalized;
    const url = new URL(window.location.href);
    url.pathname = '/';
    url.searchParams.set('roomId', normalized);
    window.history.replaceState({}, '', url);
  }

  return { roomId, joinRoom };
}

function roomFromLocation(): string {
  const url = new URL(window.location.href);
  return url.searchParams.get('roomId') ?? url.pathname.split('/').filter(Boolean)[0] ?? 'default';
}
