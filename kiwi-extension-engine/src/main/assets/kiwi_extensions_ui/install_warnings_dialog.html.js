export function getTemplate() {
  const t = document.createElement("template");
  t.innerHTML = "<style include=\"cr-shared-style\">\n  div[slot='body'] ul {\n    background-color: var(--paper-red-50);\n    margin: 0;\n    padding-bottom: 10px;\n    padding-inline-end: 10px;\n    padding-top: 10px;\n  }\n\n  @media (prefers-color-scheme: dark) {\n    div[slot='body'] ul {\n      /* TODO(dbeam): merge with --cr-input-background-color? */\n      background-color: rgba(0, 0, 0, .3);\n      color: var(--error-color);\n    }\n  }\n</style>\n<cr-dialog id=\"dialog\" close-text=\"Close\">\n  <div slot=\"title\">Install warnings</div>\n  <div slot=\"body\">\n    <ul>\n      <template is=\"dom-repeat\" items=\"[[installWarnings]]\">\n        <li>[[item]]</li>\n      </template>\n    </ul>\n  </div>\n  <div slot=\"button-container\">\n    <cr-button class=\"action-button\" on-click=\"onOkTap_\">\n      OK\n    </cr-button>\n  </div>\n</cr-dialog>\n";
  return t.content.cloneNode(true);
}
