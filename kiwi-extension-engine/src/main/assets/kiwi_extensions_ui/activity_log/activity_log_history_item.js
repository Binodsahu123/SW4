export class ActivityGroup {}
export class ActivityLogHistoryItemElement extends HTMLElement {}
if (!customElements.get("activity-log-history-item")) customElements.define("activity-log-history-item", ActivityLogHistoryItemElement);
