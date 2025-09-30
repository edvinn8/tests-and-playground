import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Photo } from 'src/app/interfaces/photo';
import { FavoritesService } from 'src/app/services/favorites.service';
import { FavoritesComponent } from './favorites.component';

const mockFavoriteService = {
  getFavorites: jasmine.createSpy('getFavorites').and.returnValue([]),
};
describe('FavoritesComponent', () => {
  let component: FavoritesComponent;
  let fixture: ComponentFixture<FavoritesComponent>;
  let favoritesService: jasmine.SpyObj<FavoritesService>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [FavoritesComponent],
      providers: [{ provide: FavoritesService, useValue: mockFavoriteService }],
    }).compileComponents();

    fixture = TestBed.createComponent(FavoritesComponent);
    component = fixture.componentInstance;
    favoritesService = TestBed.inject(
      FavoritesService
    ) as jasmine.SpyObj<FavoritesService>;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should load favorite photos on init', () => {
    const mockFavorites: Photo[] = [
      {
        id: '1',
        url: 'https://fastly.picsum.photos/id/941/100/100.jpg?hmac=3g6wF1r3d8s4ahj3tGtyKBkXct2BHDuE6ID9NbeiNVc',
      },
      {
        id: '2',
        url: 'https://fastly.picsum.photos/id/896/100/100.jpg?hmac=_jToGRL7iP8B-HahUeCVhU9FEqOfjbVBNFX_09VnTFM',
      },
    ];

    favoritesService.getFavorites.and.returnValue(mockFavorites);

    component.ngOnInit();

    expect(favoritesService.getFavorites).toHaveBeenCalled();
    expect(component.photos()).toEqual(mockFavorites);
  });

  it('should display no photos if favorites are empty', () => {
    favoritesService.getFavorites.and.returnValue([]);

    component.ngOnInit();

    expect(favoritesService.getFavorites).toHaveBeenCalled();
    expect(component.photos()).toEqual([]);
  });

  it('should update photos when favorites change', () => {
    const initialFavorites: Photo[] = [
      {
        id: '1',
        url: 'https://fastly.picsum.photos/id/941/100/100.jpg?hmac=3g6wF1r3d8s4ahj3tGtyKBkXct2BHDuE6ID9NbeiNVc',
      },
    ];
    const updatedFavorites: Photo[] = [
      {
        id: '1',
        url: 'https://fastly.picsum.photos/id/941/100/100.jpg?hmac=3g6wF1r3d8s4ahj3tGtyKBkXct2BHDuE6ID9NbeiNVc',
      },
      {
        id: '2',
        url: 'https://fastly.picsum.photos/id/896/100/100.jpg?hmac=_jToGRL7iP8B-HahUeCVhU9FEqOfjbVBNFX_09VnTFM',
      },
    ];

    favoritesService.getFavorites.and.returnValue(initialFavorites);
    component.ngOnInit();
    expect(component.photos()).toEqual(initialFavorites);

    favoritesService.getFavorites.and.returnValue(updatedFavorites);
    component.ngOnInit();
    expect(component.photos()).toEqual(updatedFavorites);
  });

  it('should render photo cards for each favorite photo', () => {
    const mockFavorites: Photo[] = [
      {
        id: '1',
        url: 'https://fastly.picsum.photos/id/941/100/100.jpg?hmac=3g6wF1r3d8s4ahj3tGtyKBkXct2BHDuE6ID9NbeiNVc',
      },
      {
        id: '2',
        url: 'https://fastly.picsum.photos/id/896/100/100.jpg?hmac=_jToGRL7iP8B-HahUeCVhU9FEqOfjbVBNFX_09VnTFM',
      },
    ];

    favoritesService.getFavorites.and.returnValue(mockFavorites);

    component.ngOnInit();
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    const photoCards = compiled.querySelectorAll('app-photo-card');
    expect(photoCards.length).toBe(mockFavorites.length);
  });

  it('should display a message when there are no favorite photos', () => {
    favoritesService.getFavorites.and.returnValue([]);

    component.ngOnInit();
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    const message = compiled.querySelector('.no-favorites-message');
    expect(message).toBeTruthy();
    expect(message?.textContent).toContain('No photos in favorites!');
  });
});
