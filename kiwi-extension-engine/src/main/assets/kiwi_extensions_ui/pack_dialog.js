// Copyright 2016 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

import 'https://kiwi-extensions.local/resources/cr_elements/cr_button/cr_button.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_input/cr_input.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_style_css.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_vars_css.m.js';
import './pack_dialog_alert.js';
import './strings.m.js';

import {CrDialogElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import {CrInputElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_input/cr_input.m.js';
import {PolymerElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
import {getTemplate} from './pack_dialog.html.js';

                                     
     
                                                                    
                                                                        
     
                                             

     
                                                                      
                                                                        
     
                                          

                                         
                
                                                       
                
                                                                             
           
 

                                              
      
                            
                               
                            
                               
                            
    
 

export class ExtensionsPackDialogElement extends PolymerElement {
  static get is() {
    return 'extensions-pack-dialog';
  }

  static get template() {
    return getTemplate();
  }

  static get properties() {
    return {
      delegate: Object,

      packDirectory_: {
        type: String,
        value: '',  // Initialized to trigger binding when attached.
      },

      keyFile_: String,
      lastResponse_: Object,
    };
  }

  delegate                    ;
          packDirectory_        ;
          keyFile_        ;
          lastResponse_                                                    ;

           connectedCallback() {
    super.connectedCallback();
    this.$.dialog.showModal();
  }

          onRootBrowse_() {
    this.delegate.choosePackRootDirectory().then(path => {
      if (path) {
        this.set('packDirectory_', path);
      }
    });
  }

          onKeyBrowse_() {
    this.delegate.choosePrivateKeyPath().then(path => {
      if (path) {
        this.set('keyFile_', path);
      }
    });
  }

          onCancelTap_() {
    this.$.dialog.cancel();
  }

          onConfirmTap_() {
    this.delegate.packExtension(
        this.packDirectory_, this.keyFile_, 0, this.onPackResponse_.bind(this));
  }

  /**
   * @param response The response from request to pack an extension.
   */
          onPackResponse_(response 
                                                                           ) {
    this.lastResponse_ = response;
  }

  /**
   * In the case that the alert dialog was a success message, the entire
   * pack-dialog should close. Otherwise, we detach the alert by setting
   * lastResponse_ null. Additionally, if the user selected "proceed anyway"
   * in the dialog, we pack the extension again with override flags.
   */
          onAlertClose_(e       ) {
    e.stopPropagation();

    if (this.lastResponse_ .status ===
        chrome.developerPrivate.PackStatus.SUCCESS) {
      this.$.dialog.close();
      return;
    }

    // This is only possible for a warning dialog.
    if (this.shadowRoot .querySelector(
                            'extensions-pack-dialog-alert') .returnValue ===
        'success') {
      this.delegate.packExtension(
          this.lastResponse_ .item_path, this.lastResponse_ .pem_path,
          this.lastResponse_ .override_flags, this.onPackResponse_.bind(this));
    }

    this.lastResponse_ = null;
  }
}

                
                                   
                                                          
   
 

customElements.define(
    ExtensionsPackDialogElement.is, ExtensionsPackDialogElement);

export const PackDialogDelegate = {};
