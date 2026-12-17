export function getTemplate() {
  const t = document.createElement("template");
  t.innerHTML = "<style include=\"cr-shared-style\"></style>\n<cr-dialog id=\"dialog\" show-on-attach>\n  <div slot=\"title\">[[computeDialogTitle_(siteToEdit)]]</div>\n  <div slot=\"body\">\n    <cr-input id=\"input\" label=\"Site URL\"\n        placeholder=\"https://example.com\"\n        value=\"{{site_}}\" on-input=\"validate_\"\n        invalid=\"[[!inputValid_]]\"\n        error-message=\"Not a valid URL\"\n        spellcheck=\"false\"\n        autofocus>\n    </cr-input>\n  </div>\n  <div slot=\"button-container\">\n    <cr-button class=\"cancel-button\" on-click=\"onCancel_\">\n      Cancel\n    </cr-button>\n    <cr-button class=\"action-button\" id=\"submit\" on-click=\"onSubmit_\"\n        disabled=\"[[computeSubmitButtonDisabled_(inputValid_, site_)]]\">\n      [[computeSubmitButtonLabel_(siteToEdit)]]\n    </cr-button>\n  </div>\n</cr-dialog>\n";
  return t.content.cloneNode(true);
}
