// Copyright 2017 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

import 'https://kiwi-extensions.local/resources/cr_elements/cr_button/cr_button.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_toggle/cr_toggle.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_toolbar/cr_toolbar.js';
import 'https://kiwi-extensions.local/resources/cr_elements/hidden_style_css.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/policy/cr_tooltip_icon.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_vars_css.m.js';
import 'https://kiwi-extensions.local/resources/polymer/v3_0/paper-styles/color.js';
import './pack_dialog.js';

import {getToastManager} from 'https://kiwi-extensions.local/resources/cr_elements/cr_toast/cr_toast_manager.js';
import {CrToggleElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_toggle/cr_toggle.m.js';
import {I18nMixin} from 'https://kiwi-extensions.local/resources/js/i18n_mixin.js';
import {listenOnce} from 'https://kiwi-extensions.local/resources/js/util.m.js';
import {PolymerElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
import {getTemplate} from './toolbar.html.js';

                                  
     
                                                             
     
                                                

                                                      
                                   

                                
                                                                           
                    
 

                                           
      
                           
                             
                              
                                
                           

                               
                                 
            
    
 

const ExtensionsToolbarElementBase = I18nMixin(PolymerElement);

export class ExtensionsToolbarElement extends ExtensionsToolbarElementBase {
  static get is() {
    return 'extensions-toolbar';
  }

  static get template() {
    return getTemplate();
  }

  static get properties() {
    return {
      extensions: Array,
      delegate: Object,

      inDevMode: {
        type: Boolean,
        value: true,
        observer: 'onInDevModeChanged_',
        reflectToAttribute: true,
      },

      devModeControlledByPolicy: Boolean,
      isChildAccount: Boolean,

      // <if expr="chromeos_ash">
      kioskEnabled: Boolean,
      // </if>

      canLoadUnpacked: Boolean,

      expanded_: Boolean,
      showPackDialog_: Boolean,

      /**
       * Prevents initiating update while update is in progress.
       */
      isUpdating_: {type: Boolean, value: false},
    };
  }

  extensions                                         ;
  delegate                 ;
  inDevMode         ;
  devModeControlledByPolicy         ;
  isChildAccount         ;

  // <if expr="chromeos_ash">
  kioskEnabled         ;
  // </if>

  canLoadUnpacked         ;

          expanded_         ;
          showPackDialog_         ;
          isUpdating_         ;

           ready() {
    super.ready();
    this.setAttribute('role', 'banner');
  }

          fire_(eventName        , detail      ) {
    this.dispatchEvent(
        new CustomEvent(eventName, {bubbles: true, composed: true, detail}));
  }

          shouldDisableDevMode_()          {
    return this.devModeControlledByPolicy || this.isChildAccount;
  }

          getTooltipText_()         {
    return this.i18n(
        this.isChildAccount ? 'controlledSettingChildRestriction' :
                              'controlledSettingPolicy');
  }

          getIcon_()         {
    return this.isChildAccount ? 'cr20:kite' : 'cr20:domain';
  }

          onDevModeToggleChange_(e                      ) {
    this.delegate.setProfileInDevMode(e.detail);
    chrome.metricsPrivate.recordUserAction(
        'Options_ToggleDeveloperMode_' + (e.detail ? 'Enabled' : 'Disabled'));
  }

          onInDevModeChanged_(_current         , previous         ) {
    const drawer = this.$.devDrawer;
    if (this.inDevMode) {
      if (drawer.hidden) {
        drawer.hidden = false;
        // Requesting the offsetTop will cause a reflow (to account for
        // hidden).
        drawer.offsetTop;
      }
    } else {
      if (previous === undefined) {
        drawer.hidden = true;
        return;
      }

      listenOnce(drawer, 'transitionend', () => {
        if (!this.inDevMode) {
          drawer.hidden = true;
        }
      });
    }
    this.expanded_ = !this.expanded_;
  }

          onLoadUnpackedTap_() {
    this.delegate.loadUnpacked()
        .then((success) => {
          if (success) {
            const toastManager = getToastManager();
            toastManager.duration = 3000;
            toastManager.show(this.i18n('toolbarLoadUnpackedDone'));
          }
        })
        .catch(loadError => {
          this.fire_('load-error', loadError);
        });
    chrome.metricsPrivate.recordUserAction('Options_LoadUnpackedExtension');
  }

          openExtensionsWebStore_() {
    window.open("https://chrome.google.com/webstore/category/extensions");
  }

          onPackTap_() {
    chrome.metricsPrivate.recordUserAction('Options_PackExtension');
    this.showPackDialog_ = true;
  }

          onPackDialogClose_() {
    this.showPackDialog_ = false;
    this.$.packExtensions.focus();
  }

  // <if expr="chromeos_ash">
          onKioskTap_() {
    this.fire_('kiosk-tap');
  }
  // </if>

          onUpdateNowTap_() {
    // If already updating, do not initiate another update.
    if (this.isUpdating_) {
      return;
    }

    this.isUpdating_ = true;

    const toastManager = getToastManager();
    // Keep the toast open indefinitely.
    toastManager.duration = 0;
    toastManager.show(this.i18n('toolbarUpdatingToast'));
    this.delegate.updateAllExtensions(this.extensions)
        .then(
            () => {
              toastManager.hide();
              toastManager.duration = 3000;
              toastManager.show(this.i18n('toolbarUpdateDone'));
              this.isUpdating_ = false;
            },
            loadError => {
              this.fire_('load-error', loadError);
              toastManager.hide();
              this.isUpdating_ = false;
            });
  }
}

                
                                   
                                                   
   
 

customElements.define(ExtensionsToolbarElement.is, ExtensionsToolbarElement);

export const ToolbarDelegate = {};
