import { Component, inject, OnInit } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterModule } from '@angular/router';

@Component({
  selector: 'app-paylife-tests',
  imports: [RouterModule, MatButtonModule],

  templateUrl: './paylife-tests.component.html',
  styleUrl: './paylife-tests.component.scss',
})
export class PaylifeTestsComponent implements OnInit {
  private router: Router = inject(Router);

  url = 'https://paylife.at/app/homescreen';

  loading = true;

  ngOnInit() {
    setTimeout(() => {
      this.loading = false;
    }, 200);
  }

  navigateToApp() {
    this.router.navigateByUrl(this.url);
  }

  openAppLink() {
    window.open(this.url, '_blank');
  }

  openAndroidIntent() {
    const url =
      'intent://paylife.at/app/explore#Intent;scheme=https;package=at.paylife.sesam;S.browser_fallback_url=https%3A%2F%2Fplay.google.com%2Fstore%2Fapps%2Fdetails%3Fid%3Dat.paylife.sesam;end';
    window.open(url, '_blank');
  }
}
