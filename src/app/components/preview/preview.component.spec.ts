import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';

import { of } from 'rxjs';
import { FavoritesService } from 'src/app/services/favorites.service';
import { PreviewComponent } from './preview.component';

const mockActivatedRoute: ActivatedRoute = {
  params: of({ id: '1' }),
} as any;

const mockPhoto = {
  id: '1',
  url: 'https://fastly.picsum.photos/id/660/100/100.jpg?hmac=Jd1VUY6L3CSOku2vSgV3XdNhX7PBj19C0rI2d9IH74c',
};

const mockFavoritesService = {
  isFavorite: jasmine.createSpy('isFavorite').and.returnValue(true),
  removeFromFavorites: jasmine.createSpy('removeFromFavorites'),
  getPhotoById: jasmine.createSpy('getPhotoById').and.returnValue(mockPhoto),
};

describe('PreviewComponent', () => {
  let component: PreviewComponent;
  let fixture: ComponentFixture<PreviewComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PreviewComponent],
      providers: [
        { provide: ActivatedRoute, useValue: mockActivatedRoute },
        { provide: FavoritesService, useValue: mockFavoritesService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(PreviewComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should load photo on init', (done) => {
    component.photo$.subscribe((photo) => {
      expect(photo).toEqual(mockPhoto);
      done();
    });
  });

  it('should show remove button if photo is favorite', () => {
    expect(component.showRemoveButton).toBeTrue();
  });

  it('should remove photo from favorites', () => {
    component.removeFromFavorites('1');
    expect(mockFavoritesService.removeFromFavorites).toHaveBeenCalledWith('1');
    expect(component.showRemoveButton).toBeFalse();
  });
});
