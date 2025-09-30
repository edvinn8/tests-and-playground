import {
  HttpClientTestingModule,
  HttpTestingController,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatSnackBarModule } from '@angular/material/snack-bar';
import { PhotosService } from './photos.service';

describe('PhotosService', () => {
  let service: PhotosService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [HttpClientTestingModule, MatSnackBarModule],
      providers: [PhotosService],
    });
    service = TestBed.inject(PhotosService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('should fetch photos with delay', (done) => {
    const mockBlob = new Blob([''], { type: 'image/jpeg' });

    service.getPhotos().subscribe((blob) => {
      expect(blob).toEqual(mockBlob);
      done();
    });

    const req = httpMock.expectOne((request) =>
      request.url.includes('https://picsum.photos/seed/')
    );
    expect(req.request.method).toBe('GET');
    req.flush(mockBlob);
  });

  it('should fetch photos without delay when noDelay is true', (done) => {
    const mockBlob = new Blob([''], { type: 'image/jpeg' });

    service.getPhotos(true).subscribe((blob) => {
      expect(blob).toEqual(mockBlob);
      done();
    });

    const req = httpMock.expectOne((request) =>
      request.url.includes('https://picsum.photos/seed/')
    );
    expect(req.request.method).toBe('GET');
    req.flush(mockBlob);
  });
});
