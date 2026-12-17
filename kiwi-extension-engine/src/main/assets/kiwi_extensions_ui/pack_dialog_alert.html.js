export function getTemplate() {
  const t = document.createElement("template");
  t.innerHTML = "<style include=\"cr-shared-style\">\n  .body {\n    white-space: pre-wrap;\n    word-break: break-word;\n  }\n</style>\n\n<cr-dialog id=\"dialog\" close-text=\"$i18n{close}\">\n  <div class=\"title\" slot=\"title\">[[title_]]</div>\n  <!-- No whitespace or new-lines allowed within the div.body tag. -->\n  <div class=\"body\" slot=\"body\">[[model.message]]</div>\n  <div class=\"button-container\" slot=\"button-container\">\n    <cr-button class$=\"[[getCancelButtonClass_(confirmLabel_)]]\"\n        on-click=\"onCancelTap_\" hidden=\"[[!cancelLabel_]]\">\n      [[cancelLabel_]]\n    </cr-button>\n    <cr-button class=\"action-button\" on-click=\"onConfirmTap_\"\n        hidden=\"[[!confirmLabel_]]\">\n      [[confirmLabel_]]\n    </cr-button>\n  </div>\n</cr-dialog>\n";
  return t.content.cloneNode(true);
}
