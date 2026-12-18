export class ActivityLogExtensionPlaceholder {}
export class ExtensionsActivityLogElement extends HTMLElement {}
if (!customElements.get("extensions-activity-log")) customElements.define("extensions-activity-log", ExtensionsActivityLogElement);
