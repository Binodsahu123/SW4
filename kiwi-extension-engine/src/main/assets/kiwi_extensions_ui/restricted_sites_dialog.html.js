import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style shared-style"></style>
<cr-dialog id="dialog" show-on-attach>
  <div slot="title">[[getDialogTitle_(firstRestrictedSite)]]</div>
  <div class="matching-restricted-sites-warning" slot="body">
    <iron-icon icon="cr:info-outline"></iron-icon>
    <span>[[getDialogWarning_(firstRestrictedSite)]]</span>
  </div>
  <div slot="button-container">
    <cr-button class="cancel-button" on-click="onCancelClick_">
      cancel
    </cr-button>
    <cr-button class="action-button" on-click="onSubmitClick_">
      matchingRestrictedSitesAllow
    </cr-button>
  </div>
</cr-dialog>
`;
}
