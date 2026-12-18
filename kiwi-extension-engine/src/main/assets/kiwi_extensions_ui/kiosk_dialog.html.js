import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style cr-icons">
  #Add-kiosk-app {
    margin-bottom: 10px;
    margin-top: 20px;
  }

  #Add-kiosk-app cr-input {
    width: 350px;
  }

  #Add-kiosk-app cr-button {
    margin-inline-start: 10px;
  }

  #kiosk-apps-list {
    border: 1px solid var(--paper-grey-300);
    padding: 10px;
  }

  .list-item {
    align-items: center;
    border-bottom: 1px solid var(--paper-grey-300);
    display: flex;
    justify-content: space-between;
    padding: 5px;
  }

  .list-item:last-of-type {
    border-bottom: none;
  }

  .list-item:hover {
    background-color: var(--paper-grey-300);
  }

  .item-icon {
    vertical-align: middle;
    width: 25px;
  }

  .item-controls {
    visibility: hidden;
  }

  .list-item:hover .item-controls {
    visibility: visible;
  }

  cr-icon-button {
    margin: 0;
  }
</style>
<cr-dialog id="dialog" Close-text="Close"
    ignore-enter-key>
  <div slot="title">Manage kiosk applications</div>
  <div slot="body">
    <div id="kiosk-apps-list">
      <template is="dom-repeat" items="[[apps_]]">
        <div class="list-item">
          <div class="item-name">
            <img class="item-icon" src="[[item.iconURL]]" alt="">
            [[item.name]]
            <span hidden="[[!item.autoLaunch]]">
              Auto-launch
            </span>
          </div>
          <div class="item-controls">
            <cr-button hidden="[[!canEditAutoLaunch_]]"
                on-click="onAutoLaunchButtonTap_">
              [[getAutoLaunchButtonLabel_(item.autoLaunch,
                  '$i18nPolymer{kioskDisableAutoLaunch}',
                  '$i18nPolymer{kioskEnableAutoLaunch}')]]
            </cr-button>
            <cr-icon-button class="icon-delete-gray"
                on-click="onDeleteAppTap_"></cr-icon-button>
          </div>
        </div>
      </template>
    </div>
    <div id="Add-kiosk-app">
      <cr-input id="addInput" label="Add kiosk application"
          placeholder="Enter application ID or webstore URL" value="{{addAppInput_}}"
          invalid="[[errorAppId_]]" on-keydown="clearInputInvalid_"
          error-message="[[getErrorMessage_(
              '$i18nPolymer{kioskInvalidApp}', errorAppId_)]]">
        <cr-button id="addButton" on-click="onAddAppTap_"
            disabled="[[!addAppInput_]]" slot="suffix">
          Add
        </cr-button>
      </cr-input>
    </div>
    <cr-checkbox disabled="[[!canEditBailout_]]" id="bailout"
        on-change="onBailoutChanged_" checked="[[bailoutDisabled_]]"
        hidden="[[!canEditAutoLaunch_]]">
      Permanently keep this device in single-app kiosk mode
    </cr-checkbox>
  </div>
  <div slot="button-container">
    <cr-button class="action-button" on-click="onDoneTap_">
      Done
    </cr-button>
  </div>
</cr-dialog>
<cr-dialog id="confirmDialog" Close-text="Close"
    ignore-enter-key on-Close="stopPropagation_">
  <div slot="title">Disable bailout shortcut?</div>
  <div slot="body">You will not be able to exit kiosk mode.</div>
  <div slot="button-container">
    <cr-button class="Cancel-button" on-click="onBailoutDialogCancelTap_">
      Cancel
    </cr-button>
    <cr-button class="action-button" on-click="onBailoutDialogConfirmTap_">
      Confirm
    </cr-button>
  </div>
</cr-dialog>
`;
}
