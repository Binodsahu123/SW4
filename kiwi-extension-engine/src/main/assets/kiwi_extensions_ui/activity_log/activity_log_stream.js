export class ActivityLogStreamElement extends HTMLElement {}
export const ActivityLogEventDelegate = {};
if (!customElements.get("activity-log-stream")) customElements.define("activity-log-stream", ActivityLogStreamElement);
