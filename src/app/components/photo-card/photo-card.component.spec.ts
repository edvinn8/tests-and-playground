import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { FavoritesService } from 'src/app/services/favorites.service';
import { PhotoCardComponent } from './photo-card.component';

const mockPhoto = {
  id: '1',
  url: 'https://fastly.picsum.photos/id/660/100/100.jpg?hmac=Jd1VUY6L3CSOku2vSgV3XdNhX7PBj19C0rI2d9IH74c',
};

describe('PhotoCardComponent', () => {
  let component: PhotoCardComponent;
  let fixture: ComponentFixture<PhotoCardComponent>;
  let router: jasmine.SpyObj<Router>;
  let favoritesService: jasmine.SpyObj<FavoritesService>;

  beforeEach(async () => {
    const routerSpy = jasmine.createSpyObj('Router', ['navigate']);
    const favoritesServiceSpy = jasmine.createSpyObj('FavoritesService', [
      'toggleFavorite',
      'isFavorite',
    ]);

    await TestBed.configureTestingModule({
      imports: [PhotoCardComponent],
      providers: [
        { provide: Router, useValue: routerSpy },
        { provide: FavoritesService, useValue: favoritesServiceSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(PhotoCardComponent);
    component = fixture.componentInstance;
    router = TestBed.inject(Router) as jasmine.SpyObj<Router>;
    favoritesService = TestBed.inject(
      FavoritesService
    ) as jasmine.SpyObj<FavoritesService>;

    fixture.componentRef.setInput('favoriteView', false);
    fixture.componentRef.setInput('photo', mockPhoto);
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should emit photoLoaded event after view init', () => {
    spyOn(component.photoLoaded, 'emit');
    component.ngAfterViewInit();
    expect(component.photoLoaded.emit).toHaveBeenCalledWith('1');
  });

  it('should navigate to photo details when photo is clicked in favorite view', () => {
    fixture.componentRef.setInput('favoriteView', true);
    component.photoClicked(mockPhoto);
    expect(router.navigate).toHaveBeenCalledWith(['/photos', '1']);
  });

  it('should toggle favorite when photo is clicked in non-favorite view', () => {
    fixture.componentRef.setInput('favoriteView', false);
    component.photoClicked(mockPhoto);
    expect(favoritesService.toggleFavorite).toHaveBeenCalledWith(mockPhoto);
  });

  it('should check if photo is favorite', () => {
    favoritesService.isFavorite.and.returnValue(true);
    expect(component.isFavorite('1')).toBeTrue();
    expect(favoritesService.isFavorite).toHaveBeenCalledWith('1');
  });
});
