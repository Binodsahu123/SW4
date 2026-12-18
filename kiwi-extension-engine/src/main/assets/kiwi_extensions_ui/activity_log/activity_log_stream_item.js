export const ARG_URL_PLACEHOLDER = "<arg_url>";
export class StreamItem {}
export class ActivityLogStreamItemElement extends HTMLElement {}
if (!customElements.get("activity-log-stream-item")) customElements.define("activity-log-stream-item", ActivityLogStreamItemElement);
