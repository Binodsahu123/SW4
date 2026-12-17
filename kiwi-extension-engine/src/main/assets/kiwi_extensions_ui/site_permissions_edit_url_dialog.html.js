import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style"></style>
<cr-dialog id="dialog" show-on-attach>
  <div slot="title">[[computeDialogTitle_(siteToEdit)]]</div>
  <div slot="body">
    <cr-input id="input" label="sitePermissionsDialogInputLabel"
        placeholder="https://example.com"
        value="{{site_}}" on-input="validate_"
        invalid="[[!inputValid_]]"
        error-message="sitePermissionsDialogInputError"
        spellcheck="false"
        autofocus>
    </cr-input>
  </div>
  <div slot="button-container">
    <cr-button class="cancel-button" on-click="onCancel_">
      cancel
    </cr-button>
    <cr-button class="action-button" id="submit" on-click="onSubmit_"
        disabled="[[computeSubmitButtonDisabled_(inputValid_, site_)]]">
      [[computeSubmitButtonLabel_(siteToEdit)]]
    </cr-button>
  </div>
</cr-dialog>
`;
}
