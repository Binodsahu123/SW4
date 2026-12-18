// Copyright 2017 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

import 'https://kiwi-extensions.local/resources/cr_elements/cr_button/cr_button.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_style_css.m.js';
import 'https://kiwi-extensions.local/resources/polymer/v3_0/paper-spinner/paper-spinner-lite.js';
import './code_section.js';
import './strings.m.js';

import {CrDialogElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import {assert} from 'https://kiwi-extensions.local/resources/js/assert_ts.js';
import {PolymerElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';

import {ExtensionsCodeSectionElement} from './code_section.js';
import {getTemplate} from './load_error.html.js';

                                    
     
                                                                  
     
                                                         
 

                                             
      
                                       
                            
    
 

export class ExtensionsLoadErrorElement extends PolymerElement {
  static get is() {
    return 'extensions-load-error';
  }

  static get template() {
    return getTemplate();
  }

  static get properties() {
    return {
      delegate: Object,
      loadError: Object,
      retrying_: Boolean,
    };
  }

  static get observers() {
    return [
      'observeLoadErrorChanges_(loadError)',
    ];
  }

  delegate                   ;
  loadError                                   ;
          retrying_         ;

  show() {
    this.$.dialog.showModal();
  }

  close() {
    this.$.dialog.close();
  }

          onRetryTap_() {
    this.retrying_ = true;
    this.delegate.retryLoadUnpacked(this.loadError.retryGuid)
        .then(
            () => {
              this.close();
            },
            loadError => {
              this.loadError = loadError;
              this.retrying_ = false;
            });
  }

          observeLoadErrorChanges_() {
    assert(this.loadError);
    const source = this.loadError.source;
    // CodeSection expects a RequestFileSourceResponse, rather than an
    // ErrorFileSource. Massage into place.
    // TODO(devlin): Make RequestFileSourceResponse use ErrorFileSource.
    const codeSectionProperties = {
      beforeHighlight: source ? source.beforeHighlight : '',
      highlight: source ? source.highlight : '',
      afterHighlight: source ? source.afterHighlight : '',
      title: '',
      message: this.loadError.error,
    };

    this.$.code.code = codeSectionProperties;
  }
}

                
                                   
                                                        
   
 

customElements.define(
    ExtensionsLoadErrorElement.is, ExtensionsLoadErrorElement);

export const LoadErrorDelegate = {};
