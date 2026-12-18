import type { ClockState } from '../../api/tournaments';

export interface ClockSample {
  state: ClockState;
  received: number;
}

export function newestClock(previous: ClockSample | undefined, incoming: ClockSample): ClockSample {
  if (!previous) return incoming;
  const oldState = previous.state;
  const newState = incoming.state;
  const isOlder = oldState.version > newState.version ||
    (oldState.version === newState.version && Date.parse(oldState.serverTime) > Date.parse(newState.serverTime));
  return isOlder ? previous : incoming;
}

export function clockAge(sample: ClockSample | undefined, now: number): number {
  if (sample?.state.clockStatus !== 'RUNNING') return 0;
  return Math.max(0, Math.floor((now - sample.received) / 1000));
}
