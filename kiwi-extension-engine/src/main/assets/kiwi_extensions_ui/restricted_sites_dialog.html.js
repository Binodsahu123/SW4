export function getTemplate() {
  const t = document.createElement("template");
  t.innerHTML = "<style include=\"cr-shared-style shared-style\"></style>\n<cr-dialog id=\"dialog\" show-on-attach>\n  <div slot=\"title\">[[getDialogTitle_(firstRestrictedSite)]]</div>\n  <div class=\"matching-restricted-sites-warning\" slot=\"body\">\n    <iron-icon icon=\"cr:info-outline\"></iron-icon>\n    <span>[[getDialogWarning_(firstRestrictedSite)]]</span>\n  </div>\n  <div slot=\"button-container\">\n    <cr-button class=\"cancel-button\" on-click=\"onCancelClick_\">\n      $i18n{cancel}\n    </cr-button>\n    <cr-button class=\"action-button\" on-click=\"onSubmitClick_\">\n      $i18n{matchingRestrictedSitesAllow}\n    </cr-button>\n  </div>\n</cr-dialog>\n";
  return t.content.cloneNode(true);
}
