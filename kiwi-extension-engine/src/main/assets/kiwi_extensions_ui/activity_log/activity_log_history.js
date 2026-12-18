export const ActivityLogPageState = { LOADING: 0, LOADED: 1 };
export class ActivityLogHistoryElement extends HTMLElement {}
export const ActivityLogDelegate = {};
if (!customElements.get("activity-log-history")) customElements.define("activity-log-history", ActivityLogHistoryElement);
