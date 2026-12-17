import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style">
  cr-input {
    margin-top: var(--cr-form-field-bottom-spacing);
    --cr-input-error-display: none;
  }

  cr-button[slot='suffix'] {
    margin-inline-start: 10px;
  }

  /* Prevent focus-outline from being chopped by bottom of dialog body. */
  cr-input {
    margin-bottom: 2px;
  }
</style>
<cr-dialog id="dialog" close-text="close">
  <div slot="title">packDialogTitle</div>
  <div slot="body">
    <div>packDialogContent</div>
    <cr-input id="rootDir" label="packDialogExtensionRoot"
        value="{{packDirectory_}}" autofocus>
      <cr-button id="rootDirBrowse" on-click="onRootBrowse_"
          slot="suffix">
        packDialogBrowse
      </cr-button>
    </cr-input>
    <cr-input id="keyFile" label="packDialogKeyFile"
        value="{{keyFile_}}">
      <cr-button id="keyFileBrowse" on-click="onKeyBrowse_"
          slot="suffix">
        packDialogBrowse
      </cr-button>
    </cr-input>
  </div>
  <div slot="button-container">
    <cr-button class="cancel-button" on-click="onCancelTap_">
      cancel
    </cr-button>
    <cr-button class="action-button" on-click="onConfirmTap_"
        disabled="[[!packDirectory_]]">
      packDialogConfirm
    </cr-button>
  </div>
</cr-dialog>
<template is="dom-if" if="[[lastResponse_]]" restamp>
  <extensions-pack-dialog-alert model="[[lastResponse_]]"
      on-close="onAlertClose_">
  </extensions-pack-dialog-alert>
</template>
`;
}
