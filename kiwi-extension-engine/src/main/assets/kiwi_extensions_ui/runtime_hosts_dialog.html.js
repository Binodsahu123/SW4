import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style cr-icons shared-style"></style>
<cr-dialog id="dialog" close-text="close">
  <div slot="title">[[computeDialogTitle_(currentSite)]]</div>
  <div slot="body">
    <cr-input id="input" label="runtimeHostsDialogInputLabel"
        placeholder="http://example.com"
        value="{{site_}}" on-input="validate_"
        invalid="[[inputInvalid_]]"
        error-message="runtimeHostsDialogInputError"
        spellcheck="false"
        autofocus>
    </cr-input>
    <div class="matching-restricted-sites-warning"
        hidden="[[!matchingRestrictedSites_.length]]">
      <iron-icon icon="cr:info-outline"></iron-icon>
      <span>[[computeMatchingRestrictedSitesWarning_(site_)]]</span>
    </div>
  </div>
  <div slot="button-container">
    <cr-button class="cancel-button" on-click="onCancelTap_">
      cancel
    </cr-button>
    <cr-button class="action-button" id="submit" on-click="onSubmitTap_"
        disabled="[[computeSubmitButtonDisabled_(inputInvalid_, site_)]]">
      [[computeSubmitButtonLabel_(currentSite)]]
    </cr-button>
  </div>
</cr-dialog>
`;
}
