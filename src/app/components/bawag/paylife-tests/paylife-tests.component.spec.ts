import { ComponentFixture, TestBed } from '@angular/core/testing';

import { PaylifeTestsComponent } from './paylife-tests.component';

describe('PaylifeTestsComponent', () => {
  let component: PaylifeTestsComponent;
  let fixture: ComponentFixture<PaylifeTestsComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaylifeTestsComponent]
    })
    .compileComponents();

    fixture = TestBed.createComponent(PaylifeTestsComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
